package cl.duoc.rednorte.triage.controller;

import cl.duoc.rednorte.triage.dto.AtencionTriageDTO;
import cl.duoc.rednorte.triage.dto.IngresoTriageDTO;
import cl.duoc.rednorte.triage.dto.ListaEsperaResponseDTO;
import cl.duoc.rednorte.triage.dto.ReporteEstadisticasDTO;
import cl.duoc.rednorte.triage.service.TriageService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/triage")
public class TriageController {

    @Autowired
    private TriageService triageService;

    // Ingresar paciente al proceso de Triage / Lista de Espera (Exclusivo Admisión)
    @PostMapping("/ingreso")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMISION', 'ADMISION', 'Admisión')")
    public ResponseEntity<?> ingresarPaciente(@Valid @RequestBody IngresoTriageDTO request) {
        try {
            ListaEsperaResponseDTO response = triageService.ingresarPaciente(request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "error", "Error al ingresar a lista de espera",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Listar pacientes en espera y en atención ordenados por prioridad de urgencia (Asistencial y Laboratorio LIS)
    @GetMapping("/activos")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ADMISION', 'ROLE_ENFERMERA', 'ROLE_LABORATORIO', 'ADMIN', 'MEDICO', 'ADMISION', 'ENFERMERA', 'LABORATORIO', 'Administrador', 'Admisión', 'Médico', 'Enfermera', 'Laboratorio')")
    public ResponseEntity<?> listarActivos() {
        try {
            List<ListaEsperaResponseDTO> lista = triageService.listarActivosPriorizados();
            return ResponseEntity.ok(lista);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Error al listar pacientes en espera",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Lista exclusiva de enfermera: pacientes PENDIENTE ingresados por Admisión
    @GetMapping("/enfermera/pendientes")
    @PreAuthorize("hasAnyAuthority('ROLE_ENFERMERA', 'ENFERMERA', 'Enfermera')")
    public ResponseEntity<?> listarPendientesEnfermera() {
        try {
            List<ListaEsperaResponseDTO> lista = triageService.listarPendientesParaEnfermera();
            return ResponseEntity.ok(lista);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Error al listar pacientes pendientes para enfermera",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Lista exclusiva del médico: pacientes EN_EVALUACION + EN_ATENCION (derivados por enfermera)
    @GetMapping("/medico/lista-espera")
    @PreAuthorize("hasAnyAuthority('ROLE_MEDICO', 'MEDICO', 'Médico')")
    public ResponseEntity<?> listarListaEsperaMedico() {
        try {
            List<ListaEsperaResponseDTO> lista = triageService.listarListaEsperaParaMedico();
            return ResponseEntity.ok(lista);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Error al listar lista de espera del médico",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Listar historial completo de ingresos a Triage
    @GetMapping("/todos")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ADMISION', 'ROLE_ENFERMERA', 'ADMIN', 'MEDICO', 'ADMISION', 'ENFERMERA', 'Admisión', 'Administrador', 'Médico', 'Enfermera')")
    public ResponseEntity<?> listarTodos() {
        try {
            List<ListaEsperaResponseDTO> lista = triageService.listarTodos();
            return ResponseEntity.ok(lista);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Error al consultar historial de triage",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Listar historial de atenciones de un paciente específico por RUT
    @GetMapping("/paciente/rut/{rut}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ADMISION', 'ROLE_ENFERMERA', 'ADMIN', 'MEDICO', 'ADMISION', 'ENFERMERA', 'Admisión', 'Administrador', 'Médico', 'Enfermera')")
    public ResponseEntity<?> listarPorPaciente(@PathVariable String rut) {
        try {
            List<ListaEsperaResponseDTO> lista = triageService.listarPorRutPaciente(rut);
            return ResponseEntity.ok(lista);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Error al consultar atenciones del paciente",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Iniciar atención de un paciente en box (Exclusivo Personal Médico)
    @PutMapping("/{id}/atender")
    @PreAuthorize("hasAnyAuthority('ROLE_MEDICO', 'MEDICO', 'Médico')")
    public ResponseEntity<?> iniciarAtencion(@PathVariable Long id, @RequestBody(required = false) AtencionTriageDTO request) {
        try {
            ListaEsperaResponseDTO response = triageService.iniciarAtencion(id, request);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "error", "Error al iniciar atención médica",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Finalizar atención y dar de alta médica con diagnóstico (Exclusivo Personal Médico y Superuser/Admin)
    @PutMapping("/{id}/alta")
    @PreAuthorize("hasAnyAuthority('ROLE_MEDICO', 'MEDICO', 'Médico', 'ROLE_ADMIN', 'ADMIN', 'Administrador')")
    public ResponseEntity<?> darAlta(@PathVariable Long id, @RequestBody(required = false) AtencionTriageDTO request) {
        try {
            ListaEsperaResponseDTO response = triageService.darAlta(id, request);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "error", "Error al dar de alta al paciente",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Reasignar médico tratante / Tomar caso en atención (Exclusivo Personal Médico y Superuser/Admin)
    @PutMapping("/{id}/reasignar")
    @PreAuthorize("hasAnyAuthority('ROLE_MEDICO', 'MEDICO', 'Médico', 'ROLE_ADMIN', 'ADMIN', 'Administrador')")
    public ResponseEntity<?> reasignarAtencion(@PathVariable Long id, @RequestBody(required = false) AtencionTriageDTO request) {
        try {
            ListaEsperaResponseDTO response = triageService.reasignarAtencion(id, request);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "error", "Error al reasignar atención médica",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Reporte consolidado y estadísticas por pantalla
    @GetMapping("/reportes")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ADMISION', 'ROLE_ENFERMERA', 'ADMIN', 'MEDICO', 'ADMISION', 'ENFERMERA', 'Admisión', 'Administrador')")
    public ResponseEntity<?> obtenerReportes() {
        try {
            ReporteEstadisticasDTO reportes = triageService.obtenerReportesEstadisticos();
            return ResponseEntity.ok(reportes);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "error", "Error al obtener estadísticas de reporte",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    // Clasificar triage y derivar al médico (Exclusivo Enfermera / TENS y Superuser/Admin)
    @PatchMapping("/{id}/clasificar")
    @PreAuthorize("hasAnyAuthority('ROLE_ENFERMERA', 'ENFERMERA', 'Enfermera', 'ROLE_ADMIN', 'ADMIN', 'Administrador')")
    public ResponseEntity<?> clasificarTriage(@PathVariable Long id, @RequestBody Map<String, String> body) {
        try {
            String nivelUrgencia   = body.getOrDefault("nivelUrgencia", "MEDIA");
            String medicoTratante  = body.getOrDefault("medicoTratante", null);
            String observaciones   = body.getOrDefault("observaciones", null);
            ListaEsperaResponseDTO response = triageService.clasificarTriage(id, nivelUrgencia, medicoTratante, observaciones);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "error", "Error al clasificar triage",
                    "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
            ));
        }
    }

    @Autowired
    private cl.duoc.rednorte.farmacia.repository.DispensacionRecetaRepository dispensacionRecetaRepository;

    @Autowired
    private cl.duoc.rednorte.service.PdfGeneratorService pdfGeneratorService;

    // Descargar PDF oficial de la receta / epicrisis emitida tras el alta
    @GetMapping("/{id}/receta-pdf")
    public ResponseEntity<byte[]> descargarRecetaPdf(@PathVariable Long id) {
        cl.duoc.rednorte.farmacia.model.DispensacionReceta receta = dispensacionRecetaRepository.findByIdListaEspera(id)
                .orElseGet(() -> {
                    // Si no está por idListaEspera, buscar por ID directo
                    return dispensacionRecetaRepository.findById(id)
                            .orElseThrow(() -> new RuntimeException("No se encontró receta emitida para la atención N° " + id));
                });

        byte[] pdfBytes = pdfGeneratorService.generarRecetaEpicrisisPdf(receta);

        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("inline", String.format("receta_urgencia_%s_%d.pdf", receta.getRutPaciente(), receta.getIdListaEspera()));
        headers.setContentLength(pdfBytes.length);

        return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);
    }
}
