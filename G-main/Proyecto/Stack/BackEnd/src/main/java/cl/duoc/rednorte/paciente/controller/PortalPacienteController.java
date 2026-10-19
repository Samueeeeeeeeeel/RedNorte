package cl.duoc.rednorte.paciente.controller;

import cl.duoc.rednorte.auth_service.model.Usuario;
import cl.duoc.rednorte.auth_service.repository.UsuarioRepository;
import cl.duoc.rednorte.farmacia.model.DispensacionReceta;
import cl.duoc.rednorte.farmacia.repository.DispensacionRecetaRepository;
import cl.duoc.rednorte.paciente.dto.PacienteResponseDTO;
import cl.duoc.rednorte.paciente.service.PacienteService;
import cl.duoc.rednorte.service.PdfGeneratorService;
import cl.duoc.rednorte.triage.dto.ListaEsperaResponseDTO;
import cl.duoc.rednorte.triage.model.ListaEspera;
import cl.duoc.rednorte.triage.repository.ListaEsperaRepository;
import cl.duoc.rednorte.triage.service.TriageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/portal-paciente")
@RequiredArgsConstructor
@Slf4j
@CrossOrigin(origins = "*")
public class PortalPacienteController {

    private final TriageService triageService;
    private final PacienteService pacienteService;
    private final ListaEsperaRepository listaEsperaRepository;
    private final DispensacionRecetaRepository dispensacionRepository;
    private final UsuarioRepository usuarioRepository;
    private final PdfGeneratorService pdfGeneratorService;
    private final cl.duoc.rednorte.producer.AuditLogProducer auditLogProducer;

    // ── 1. Historial Personal de Atenciones de Urgencia ──
    @GetMapping("/mis-atenciones")
    @PreAuthorize("hasAnyAuthority('ROLE_PACIENTE', 'ROLE_ADMIN', 'ADMIN', 'PACIENTE', 'Paciente', 'ROLE_MEDICO', 'ROLE_ENFERMERA')")
    public ResponseEntity<?> obtenerMisAtenciones(
            @RequestParam(required = false) String rutParam,
            Authentication authentication) {
        try {
            String rut = resolverRutPaciente(authentication, rutParam);
            List<ListaEsperaResponseDTO> atenciones = triageService.listarPorRutPaciente(rut);
            return ResponseEntity.ok(atenciones);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Error al obtener atenciones"));
        }
    }

    // ── 2. Perfil y Ficha del Paciente Autenticado ──
    @GetMapping("/mi-perfil")
    @PreAuthorize("hasAnyAuthority('ROLE_PACIENTE', 'ROLE_ADMIN', 'ADMIN', 'PACIENTE', 'Paciente', 'ROLE_MEDICO', 'ROLE_ENFERMERA')")
    public ResponseEntity<?> obtenerMiPerfil(
            @RequestParam(required = false) String rutParam,
            Authentication authentication) {
        try {
            String rut = resolverRutPaciente(authentication, rutParam);
            PacienteResponseDTO perfil = pacienteService.buscarPorRut(rut);
            return ResponseEntity.ok(perfil);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Perfil no encontrado"));
        }
    }

    // ── 3. Descarga Oficial de Epicrisis / Receta Digital (PDF) ──
    @GetMapping("/mis-documentos/{idListaEspera}/pdf")
    @PreAuthorize("hasAnyAuthority('ROLE_PACIENTE', 'ROLE_ADMIN', 'ADMIN', 'PACIENTE', 'Paciente', 'ROLE_MEDICO', 'ROLE_ENFERMERA')")
    public ResponseEntity<byte[]> descargarDocumentoPdf(
            @PathVariable Long idListaEspera,
            @RequestParam(required = false) String rutParam,
            Authentication authentication) {

        ListaEspera atencion = listaEsperaRepository.findById(idListaEspera)
                .orElseThrow(() -> new RuntimeException("Registro de atención médica no encontrado con ID: " + idListaEspera));

        String rutAuth = resolverRutPaciente(authentication, rutParam);
        String rutAtencion = (atencion.getPaciente() != null && atencion.getPaciente().getUsuario() != null)
                ? atencion.getPaciente().getUsuario().getRut()
                : "";

        // Control de aislamiento de seguridad IDOR (a menos que sea administrador)
        boolean esAdmin = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().contains("ADMIN"));

        if (!esAdmin && !rutAuth.equalsIgnoreCase(rutAtencion)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        byte[] pdfBytes;
        Optional<DispensacionReceta> recetaOpt = dispensacionRepository.findByIdListaEspera(idListaEspera);
        if (recetaOpt.isPresent()) {
            pdfBytes = pdfGeneratorService.generarRecetaEpicrisisPdf(recetaOpt.get());
        } else {
            pdfBytes = pdfGeneratorService.generarEpicrisisDesdeListaEspera(atencion);
        }

        // Emitir log de auditoría clínica AMQP
        try {
            auditLogProducer.registrarAuditoria(new cl.duoc.rednorte.producer.dto.AuditLogDTO(
                    "PORTAL_PACIENTE",
                    "DESCARGA_DOCUMENTO_PDF",
                    rutAtencion,
                    authentication != null ? authentication.getName() : "paciente_portal",
                    "Descarga oficial de Epicrisis/Receta Digital PDF para atención ID: " + idListaEspera,
                    java.time.LocalDateTime.now()
            ));
        } catch (Exception ex) {
            log.warn("No se pudo emitir log de auditoría para descarga PDF: {}", ex.getMessage());
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("inline", String.format("epicrisis_%s_%d.pdf", rutAtencion, idListaEspera));
        headers.setContentLength(pdfBytes.length);

        return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);
    }

    // Resuelve el RUT a partir del JWT autenticado o parámetro fallback
    private String resolverRutPaciente(Authentication authentication, String rutParam) {
        if (rutParam != null && !rutParam.isBlank()) {
            return rutParam.trim();
        }
        if (authentication == null || authentication.getName() == null) {
            throw new RuntimeException("Usuario no autenticado");
        }
        String principal = authentication.getName().trim();

        // Si el principal ya es un RUT o formato de RUT
        if (principal.contains("-")) {
            return principal;
        }

        // Si el principal es un email, buscar su usuario correspondiente
        Optional<Usuario> userOpt = usuarioRepository.findByEmail(principal);
        if (userOpt.isPresent()) {
            return userOpt.get().getRut();
        }

        // Si es username directo
        Optional<Usuario> userRutOpt = usuarioRepository.findByRut(principal);
        if (userRutOpt.isPresent()) {
            return userRutOpt.get().getRut();
        }

        return principal;
    }
}
