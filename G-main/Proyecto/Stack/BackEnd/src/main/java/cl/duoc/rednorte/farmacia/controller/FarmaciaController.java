package cl.duoc.rednorte.farmacia.controller;

import cl.duoc.rednorte.farmacia.model.DispensacionReceta;
import cl.duoc.rednorte.farmacia.model.InventarioFarmacia;
import cl.duoc.rednorte.farmacia.repository.DispensacionRecetaRepository;
import cl.duoc.rednorte.farmacia.repository.InventarioFarmaciaRepository;
import cl.duoc.rednorte.service.FirebaseEventPublisher;
import cl.duoc.rednorte.service.PdfGeneratorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/farmacia")
@RequiredArgsConstructor
@Slf4j
public class FarmaciaController {

    private final DispensacionRecetaRepository dispensacionRepository;
    private final InventarioFarmaciaRepository inventarioRepository;
    private final PdfGeneratorService pdfGeneratorService;
    private final FirebaseEventPublisher firebaseEventPublisher;

    // ── 1. Listar Órdenes de Recetas / Picking ──
    @GetMapping("/recetas")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ROLE_FARMACEUTICO', 'ROLE_FARMACIA', 'ADMIN', 'MEDICO', 'ENFERMERA', 'FARMACEUTICO', 'FARMACIA', 'Administrador', 'Médico', 'Enfermera', 'Farmacéutico', 'Farmacia')")
    public ResponseEntity<List<DispensacionReceta>> listarRecetas(@RequestParam(required = false) String estado) {
        if (estado != null && !estado.isBlank()) {
            return ResponseEntity.ok(dispensacionRepository.findByEstadoOrderByFechaEmisionDesc(estado.toUpperCase().trim()));
        }
        return ResponseEntity.ok(dispensacionRepository.findAllByOrderByFechaEmisionDesc());
    }

    // ── 2. Confirmar Entrega / Despacho ──
    @PutMapping("/recetas/{id}/entregar")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FARMACEUTICO', 'ROLE_FARMACIA', 'ROLE_ENFERMERA', 'ADMIN', 'FARMACEUTICO', 'FARMACIA', 'ENFERMERA', 'Administrador', 'Farmacéutico', 'Farmacia', 'Enfermera')")
    public ResponseEntity<?> entregarReceta(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        DispensacionReceta receta = dispensacionRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Orden de receta no encontrada con ID: " + id));

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String responsable = (body != null && body.containsKey("despachadoPor")) 
                ? body.get("despachadoPor") 
                : (auth != null ? auth.getName() : "Químico Farmacéutico");

        receta.setEstado("ENTREGADO");
        receta.setFechaEntrega(LocalDateTime.now());
        receta.setDespachadoPor(responsable);

        DispensacionReceta guardada = dispensacionRepository.save(receta);
        
        // Descontar del inventario de bodega en tiempo real
        descontarStockDeReceta(receta);

        try {
            firebaseEventPublisher.publishTriageUpdate();
        } catch (Exception ignored) {}

        return ResponseEntity.ok(guardada);
    }

    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();

    private void descontarStockDeReceta(DispensacionReceta receta) {
        if (receta.getFarmacosDetalle() == null || receta.getFarmacosDetalle().isBlank()) {
            return;
        }

        try {
            List<InventarioFarmacia> inventario = inventarioRepository.findAll();
            String detalle = receta.getFarmacosDetalle().trim();

            if (detalle.startsWith("[") && detalle.endsWith("]")) {
                com.fasterxml.jackson.databind.JsonNode rootNode = objectMapper.readTree(detalle);
                if (rootNode.isArray()) {
                    for (com.fasterxml.jackson.databind.JsonNode itemNode : rootNode) {
                        String principio = itemNode.has("principioActivo") ? itemNode.get("principioActivo").asText() : "";
                        if (!principio.isBlank()) {
                            descontarItemInventario(principio, inventario);
                        }
                    }
                }
            } else {
                String[] items = detalle.split("[,;\n]");
                for (String it : items) {
                    if (!it.isBlank()) {
                        descontarItemInventario(it.trim(), inventario);
                    }
                }
            }
        } catch (Exception e) {
            log.error("⚠️ Error al descontar stock de bodega para receta #{}: {}", receta.getIdDispensacion(), e.getMessage());
        }
    }

    private void descontarItemInventario(String principioPrescrito, List<InventarioFarmacia> inventario) {
        String query = principioPrescrito.toLowerCase().trim();
        for (InventarioFarmacia med : inventario) {
            String act = med.getPrincipioActivo().toLowerCase().trim();
            if (query.contains(act) || act.contains(query)) {
                int stockPrevio = med.getStockActual() != null ? med.getStockActual() : 0;
                int nuevoStock = Math.max(0, stockPrevio - 1);
                med.setStockActual(nuevoStock);
                inventarioRepository.save(med);
                log.info("📦 [BODEGA DISPENSACIÓN] Fármaco '{}' descontado ({} -> {} un.) para receta", med.getPrincipioActivo(), stockPrevio, nuevoStock);
                break;
            }
        }
    }

    // ── 3. Listar Inventario / Bodega ──
    @GetMapping("/inventario")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ROLE_FARMACEUTICO', 'ROLE_FARMACIA', 'ADMIN', 'MEDICO', 'ENFERMERA', 'FARMACEUTICO', 'FARMACIA', 'Administrador', 'Médico', 'Enfermera', 'Farmacéutico', 'Farmacia')")
    public ResponseEntity<List<InventarioFarmacia>> listarInventario() {
        return ResponseEntity.ok(inventarioRepository.findAllByOrderByPrincipioActivoAsc());
    }

    // ── 4. Ajustar Stock Manual ──
    @PutMapping("/inventario/{id}/stock")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_FARMACEUTICO', 'ROLE_FARMACIA', 'ROLE_ENFERMERA', 'ADMIN', 'FARMACEUTICO', 'FARMACIA', 'ENFERMERA', 'Administrador', 'Farmacéutico', 'Farmacia', 'Enfermera')")
    public ResponseEntity<?> ajustarStock(@PathVariable Long id, @RequestBody Map<String, Integer> body) {
        InventarioFarmacia item = inventarioRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Medicamento no encontrado con ID: " + id));

        if (body.containsKey("stockActual")) {
            item.setStockActual(Math.max(0, body.get("stockActual")));
        }
        if (body.containsKey("stockMinimo")) {
            item.setStockMinimo(Math.max(0, body.get("stockMinimo")));
        }

        InventarioFarmacia guardado = inventarioRepository.save(item);

        try {
            firebaseEventPublisher.publishTriageUpdate();
        } catch (Exception ignored) {}

        return ResponseEntity.ok(guardado);
    }

    // ── 5. Descargar Receta / Epicrisis PDF ──
    @GetMapping("/recetas/{id}/pdf")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ROLE_FARMACEUTICO', 'ROLE_FARMACIA', 'ADMIN', 'MEDICO', 'ENFERMERA', 'FARMACEUTICO', 'FARMACIA', 'Administrador', 'Médico', 'Enfermera', 'Farmacéutico', 'Farmacia')")
    public ResponseEntity<byte[]> descargarRecetaPdf(@PathVariable Long id) {
        DispensacionReceta receta = dispensacionRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Receta no encontrada con ID: " + id));

        byte[] pdfBytes = pdfGeneratorService.generarRecetaEpicrisisPdf(receta);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("inline", String.format("receta_%s_%d.pdf", receta.getRutPaciente(), receta.getIdDispensacion()));
        headers.setContentLength(pdfBytes.length);

        return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);
    }
}
