package cl.duoc.rednorte.auth_service.controller;

import cl.duoc.rednorte.auth_service.dto.LoginRequestDTO;
import cl.duoc.rednorte.auth_service.dto.LoginResponseDTO;
import cl.duoc.rednorte.auth_service.dto.RegistroRequestDTO;
import cl.duoc.rednorte.auth_service.dto.UsuarioResponseDTO;
import cl.duoc.rednorte.auth_service.service.AuthService;
import cl.duoc.rednorte.auth_service.service.OtpService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// Controlador REST publico y protegido para autenticacion y registro
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private AuthService authService;

    @Autowired
    private cl.duoc.rednorte.auth_service.repository.UsuarioRepository usuarioRepository;

    // Resuelve dinámicamente el correo electrónico a partir del RUT (protegido contra enumeración anónima SEC-05)
    @GetMapping("/resolver-rut/{rut}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> resolverEmailPorRut(@PathVariable String rut) {
        return usuarioRepository.findByRut(rut)
                .filter(u -> u.getEstado() != null && u.getEstado())
                .map(u -> ResponseEntity.ok(Map.of("email", u.getEmail(), "nombre", u.getNombre() != null ? u.getNombre() : "")))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "No existe un usuario activo con el RUT solicitado")));
    }

    // Inicia sesión y retorna un token JWT
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequestDTO request) {
        try {
            LoginResponseDTO response = authService.login(request);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "error", "Credenciales inválidas",
                            "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
                    ));
        }
    }

    // Login con Firebase: verifica criptográficamente el ID Token con Firebase Admin SDK (MC-02 / SEC-01 & SEC-04)
    @PostMapping("/firebase-login")
    public ResponseEntity<?> firebaseLogin(@RequestBody Map<String, String> request) {
        try {
            String idToken = request.get("idToken");

            if (idToken == null || idToken.isBlank()) {
                return ResponseEntity
                        .status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of(
                                "error", "Token Firebase requerido",
                                "mensaje", "Se requiere un idToken firmado válido de Firebase Authentication."
                        ));
            }

            com.google.firebase.auth.FirebaseToken decodedToken =
                    com.google.firebase.auth.FirebaseAuth.getInstance().verifyIdToken(idToken);
            String emailVerificado = decodedToken.getEmail();

            if (emailVerificado == null || emailVerificado.isBlank()) {
                return ResponseEntity
                        .status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "El token verificado no contiene un correo institucional válido"));
            }

            LoginResponseDTO response = authService.firebaseLogin(emailVerificado);

            // Si el rol requiere 2FA obligatorio, NO emitir el JWT definitivo hasta superar /verificar-otp (SEC-04)
            if (OtpService.requiere2FA(new java.util.ArrayList<>(response.getRoles()))) {
                return ResponseEntity.ok(new LoginResponseDTO(
                        null,
                        "OTP_REQUIRED",
                        response.getIdUsuario(),
                        response.getNombre(),
                        response.getEmail(),
                        response.getRoles(),
                        0L
                ));
            }

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "error", "Error de autenticación Firebase",
                            "mensaje", "Token Firebase inválido, expirado o no verificado."
                    ));
        }
    }

    // ─────────────────────────────────────────────────────────────────
    // DOBLE FACTOR (2FA) — OTP por Correo Institucional
    // Solo obligatorio para ROLE_ADMIN y ROLE_MEDICO
    // ─────────────────────────────────────────────────────────────────

    @Autowired
    private OtpService otpService;

    /**
     * PASO 1 del 2FA: El frontend llama a este endpoint DESPUÉS de que
     * Firebase Auth valida correo + contraseña.
     * El backend genera un código OTP de 6 dígitos y lo envía al correo del funcionario.
     *
     * Body: { "email": "admin@rednorte.cl", "nombre": "Dr. García" }
     */
    @PostMapping("/solicitar-otp")
    public ResponseEntity<?> solicitarOtp(@RequestBody Map<String, String> request) {
        String email = request.get("email");
        String nombre = request.getOrDefault("nombre", "Funcionario");

        if (email == null || email.isBlank()) {
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "El campo email es requerido"));
        }

        try {
            otpService.generarYEnviarOtp(email, nombre);
            return ResponseEntity.ok(Map.of(
                    "mensaje", "Código de verificación enviado al correo institucional",
                    "email",   email
            ));
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of(
                            "error",   "No se pudo enviar el código de verificación",
                            "detalle", e.getMessage() != null ? e.getMessage() : "Error desconocido"
                    ));
        }
    }

    /**
     * PASO 2 del 2FA: El frontend envía el código de 6 dígitos ingresado por el funcionario.
     * Si es válido y no expiró, el backend emite el JWT institucional definitivo.
     *
     * Body: { "email": "admin@rednorte.cl", "codigo": "482910" }
     */
    @PostMapping("/verificar-otp")
    public ResponseEntity<?> verificarOtp(@RequestBody Map<String, String> request) {
        String email  = request.get("email");
        String codigo = request.get("codigo");

        if (email == null || email.isBlank() || codigo == null || codigo.isBlank()) {
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Los campos email y codigo son requeridos"));
        }

        boolean valido = otpService.validarOtp(email, codigo);

        if (!valido) {
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "error",   "Código inválido o expirado",
                            "mensaje", "El código ingresado no es correcto o ya venció. Solicita uno nuevo."
                    ));
        }

        // Código correcto → emitir el JWT institucional definitivo
        try {
            LoginResponseDTO response = authService.firebaseLogin(email);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "error",   "Error al emitir credenciales",
                            "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
                    ));
        }
    }

    // Extrae el email del payload de un Firebase ID Token (sin validación criptográfica completa,
    // ya que Firebase Auth SDK en el frontend ya validó la identidad)
    private String extraerEmailDeFirebaseToken(String idToken) {
        try {
            String[] parts = idToken.split("\\.");
            if (parts.length < 2) {
                throw new RuntimeException("Token Firebase con formato inválido");
            }
            String payload = new String(java.util.Base64.getUrlDecoder().decode(parts[1]));
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            com.fasterxml.jackson.databind.JsonNode node = mapper.readTree(payload);
            String email = node.has("email") ? node.get("email").asText() : null;
            if (email == null || email.isBlank()) {
                throw new RuntimeException("El token de Firebase no contiene email");
            }
            return email;
        } catch (RuntimeException re) {
            throw re;
        } catch (Exception e) {
            throw new RuntimeException("Error al decodificar token de Firebase: " + e.getMessage());
        }
    }


    // Registra un nuevo paciente y su ficha médica
    @PostMapping("/registro")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_ADMISION', 'ADMIN', 'ADMISION', 'Admisión', 'Administrador')")
    public ResponseEntity<?> registrarPaciente(@RequestBody RegistroRequestDTO request) {
        try {
            String mensaje = authService.registrarPaciente(request);
            return ResponseEntity
                    .status(HttpStatus.CREATED)
                    .body(Map.of("mensaje", mensaje));
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of(
                            "error", "Error en el registro",
                            "mensaje", e.getMessage() != null ? e.getMessage() : "Error al guardar en base de datos"
                    ));
        }
    }

    // Registra personal administrativo (Solo accesible por ROLE_ADMIN)
    @PostMapping("/admin/registro")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR') or hasRole('ADMIN')")
    public ResponseEntity<?> registrarAdmin(
            @RequestBody RegistroRequestDTO request,
            @RequestParam(defaultValue = "ROLE_MEDICO") String rol) {
        try {
            String mensaje = authService.registrarUsuarioAdmin(request, rol);
            return ResponseEntity
                    .status(HttpStatus.CREATED)
                    .body(Map.of("mensaje", mensaje));
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of(
                            "error", "Error en el registro de admin",
                            "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
                    ));
        }
    }

    // Valida tokens externamente (uso interno para microservicios)
    @PostMapping("/validar")
    public ResponseEntity<?> validarToken(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                return ResponseEntity
                        .status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "Header Authorization inválido o ausente"));
            }
            String token = authHeader.substring(7);
            LoginResponseDTO response = authService.validarToken(token);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "error", "Token inválido o expirado",
                            "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
                    ));
        }
    }

    // Permite al usuario autenticado cambiar su contraseña temporal
    @PutMapping("/cambiar-password")
    public ResponseEntity<?> cambiarPassword(
            @RequestBody cl.duoc.rednorte.auth_service.dto.CambioPasswordDTO request,
            org.springframework.security.core.Authentication authentication) {
        try {
            if (authentication == null || authentication.getName() == null) {
                return ResponseEntity
                        .status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "No autorizado", "mensaje", "Sesión inválida o expirada"));
            }
            authService.cambiarPassword(authentication.getName(), request);
            return ResponseEntity.ok(Map.of("mensaje", "Contraseña actualizada exitosamente"));
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of(
                            "error", "Error al cambiar contraseña",
                            "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
                    ));
        }
    }

    // Listado de médicos para triage y asignación clínica
    @GetMapping("/medicos")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_MEDICO', 'MEDICO', 'ROLE_ADMISION', 'ADMISION', 'ROLE_ENFERMERA', 'ENFERMERA')")
    public ResponseEntity<?> listarMedicosActivos() {
        try {
            List<UsuarioResponseDTO> medicos = authService.listarUsuarios("MEDICO");
            return ResponseEntity.ok(medicos);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Error al listar médicos", "mensaje", e.getMessage()));
        }
    }

    // Listado de usuarios para el panel administrativo
    @GetMapping("/admin/usuarios")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR') or hasRole('ADMIN')")
    public ResponseEntity<?> listarUsuariosAdmin(@RequestParam(required = false) String rol) {
        try {
            List<UsuarioResponseDTO> usuarios = authService.listarUsuarios(rol);
            return ResponseEntity.ok(usuarios);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of(
                            "error", "Error al listar usuarios",
                            "mensaje", e.getMessage() != null ? e.getMessage() : "Error desconocido"
                    ));
        }
    }

    // Activar usuario institucional
    @PatchMapping("/admin/usuarios/{id}/activar")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR') or hasRole('ADMIN')")
    public ResponseEntity<?> activarUsuarioAdmin(@PathVariable Long id) {
        try {
            String mensaje = authService.activarUsuario(id);
            return ResponseEntity.ok(Map.of("mensaje", mensaje));
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Error al activar usuario"));
        }
    }

    // Desactivar usuario institucional
    @PatchMapping("/admin/usuarios/{id}/desactivar")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR') or hasRole('ADMIN')")
    public ResponseEntity<?> desactivarUsuarioAdmin(@PathVariable Long id) {
        try {
            String mensaje = authService.desactivarUsuario(id);
            return ResponseEntity.ok(Map.of("mensaje", mensaje));
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Error al desactivar usuario"));
        }
    }

    // Editar usuario institucional (Nombre, Email, Especialidad, Contraseña)
    @PutMapping("/admin/usuarios/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR') or hasRole('ADMIN')")
    public ResponseEntity<?> editarUsuarioAdmin(
            @PathVariable Long id,
            @RequestBody cl.duoc.rednorte.auth_service.dto.UsuarioAdminUpdateDTO dto) {
        try {
            UsuarioResponseDTO actualizado = authService.actualizarUsuarioAdmin(id, dto);
            return ResponseEntity.ok(actualizado);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Error al actualizar usuario", "mensaje", e.getMessage()));
        }
    }
}
