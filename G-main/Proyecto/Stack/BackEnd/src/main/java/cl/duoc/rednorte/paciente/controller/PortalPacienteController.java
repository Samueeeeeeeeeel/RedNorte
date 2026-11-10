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
import org.springframework.security.access.AccessDeniedException;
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
        } catch (AccessDeniedException ade) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", ade.getMessage()));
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
        } catch (AccessDeniedException ade) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", ade.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Perfil no encontrado"));
        }
    }

    // ── 3. Descarga Oficial de Epicrisis / Receta Digital (PDF) ──
    @GetMapping("/mis-documentos/{idListaEspera}/pdf")
    @PreAuthorize("hasAnyAuthority('ROLE_PACIENTE', 'ROLE_ADMIN', 'ADMIN', 'PACIENTE', 'Paciente', 'ROLE_MEDICO', 'ROLE_ENFERMERA')")
    public ResponseEntity<?> descargarDocumentoPdf(
            @PathVariable Long idListaEspera,
            @RequestParam(required = false) String rutParam,
            Authentication authentication) {

        ListaEspera atencion = listaEsperaRepository.findById(idListaEspera)
                .orElse(null);

        if (atencion == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Registro de atención médica no encontrado con ID: " + idListaEspera));
        }

        String rutAuth;
        try {
            rutAuth = resolverRutPaciente(authentication, rutParam);
        } catch (AccessDeniedException ade) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", ade.getMessage()));
        }

        String rutAtencion = (atencion.getPaciente() != null && atencion.getPaciente().getUsuario() != null)
                ? atencion.getPaciente().getUsuario().getRut()
                : "";

        // Control de aislamiento de seguridad IDOR (solo administradores/médicos/enfermeras pueden acceder a atenciones ajenas)
        boolean esStaff = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> {
                    String auth = a.getAuthority().toUpperCase();
                    return auth.contains("ADMIN") || auth.contains("MEDICO") || auth.contains("ENFERMERA");
                });

        if (!esStaff && !rutAuth.equalsIgnoreCase(rutAtencion)) {
            log.warn("🚨 [SEGURIDAD - IDOR PREVENIDO] Paciente '{}' intentó descargar documento clínico ID {} perteneciente a '{}'",
                    rutAuth, idListaEspera, rutAtencion);
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Acceso denegado: El documento clínico no pertenece a su historial."));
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

    // Resuelve el RUT a partir del JWT autenticado, garantizando que un paciente ordinario
    // no pueda consultar los datos de otros pacientes mediante manipulación de parámetros (BOLA / IDOR).
    private String resolverRutPaciente(Authentication authentication, String rutParam) {
        if (authentication == null || authentication.getName() == null) {
            throw new AccessDeniedException("Usuario no autenticado");
        }
        String principal = authentication.getName().trim();

        // 1. Obtener el RUT propio asociado al usuario autenticado
        String rutAutenticado;
        if (principal.contains("-")) {
            rutAutenticado = principal;
        } else {
            Optional<Usuario> userOpt = usuarioRepository.findByEmail(principal);
            if (userOpt.isPresent()) {
                rutAutenticado = userOpt.get().getRut();
            } else {
                Optional<Usuario> userRutOpt = usuarioRepository.findByRut(principal);
                rutAutenticado = userRutOpt.map(Usuario::getRut).orElse(principal);
            }
        }

        // 2. Si no se especificó rutParam, retornar siempre el propio
        if (rutParam == null || rutParam.isBlank()) {
            return rutAutenticado;
        }

        String rutParamLimpio = rutParam.trim();

        // Si el rutParam coincide con el suyo, es válido
        if (rutParamLimpio.equalsIgnoreCase(rutAutenticado)) {
            return rutAutenticado;
        }

        // 3. Si se solicita un rutParam distinto, solo se permite a roles clínicos o administrativos
        boolean esPersonalAutorizado = authentication.getAuthorities().stream()
                .anyMatch(a -> {
                    String auth = a.getAuthority().toUpperCase();
                    return auth.contains("ADMIN") || auth.contains("MEDICO") || auth.contains("ENFERMERA");
                });

        if (esPersonalAutorizado) {
            log.info("ℹ️ [AUDITORÍA CLÍNICA] Personal autorizado '{}' consultando perspectiva de paciente '{}'",
                    principal, rutParamLimpio);
            return rutParamLimpio;
        }

        // 4. Intento no autorizado de acceso a datos de terceros (BOLA/IDOR)
        log.warn("🚨 [ALERTA DE SEGURIDAD - BOLA/IDOR BLOQUEADO] Usuario '{}' (RUT: '{}') intentó acceder a datos del paciente '{}'",
                principal, rutAutenticado, rutParamLimpio);
        throw new AccessDeniedException("Acceso denegado: No cuenta con autorización para consultar datos de otros pacientes.");
    }
}
