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
@CrossOrigin(origins = "http://localhost:4200")
public class TriageController {

    @Autowired
    private TriageService triageService;

    // Ingresar paciente al proceso de Triage / Lista de Espera
    @PostMapping("/ingreso")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ADMISION', 'ADMIN', 'MEDICO', 'ADMISION', 'Admisión', 'Administrador')")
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

    // Listar pacientes en espera y en atención ordenados por prioridad de urgencia
    @GetMapping("/activos")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ADMISION', 'ADMIN', 'MEDICO', 'ADMISION', 'Admisión', 'Administrador')")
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

    // Listar historial completo de ingresos a Triage
    @GetMapping("/todos")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ADMISION', 'ADMIN', 'MEDICO', 'ADMISION', 'Admisión', 'Administrador')")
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

    // Iniciar atención de un paciente (Cambio de estado a EN_ATENCION)
    @PutMapping("/{id}/atender")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ADMIN', 'MEDICO', 'Administrador')")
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

    // Finalizar atención y dar de alta médica (Cambio de estado a ATENDIDO)
    @PutMapping("/{id}/alta")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ADMIN', 'MEDICO', 'Administrador')")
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

    // Reporte consolidado y estadísticas por pantalla
    @GetMapping("/reportes")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ADMISION', 'ADMIN', 'MEDICO', 'ADMISION', 'Admisión', 'Administrador')")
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
}
