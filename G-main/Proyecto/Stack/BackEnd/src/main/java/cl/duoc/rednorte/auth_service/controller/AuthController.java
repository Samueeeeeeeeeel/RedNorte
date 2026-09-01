package cl.duoc.rednorte.auth_service.controller;

import cl.duoc.rednorte.auth_service.dto.LoginRequestDTO;
import cl.duoc.rednorte.auth_service.dto.LoginResponseDTO;
import cl.duoc.rednorte.auth_service.dto.RegistroRequestDTO;
import cl.duoc.rednorte.auth_service.dto.UsuarioResponseDTO;
import cl.duoc.rednorte.auth_service.service.AuthService;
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

    // Resuelve dinámicamente el correo electrónico a partir del RUT para autenticación Firebase
    @GetMapping("/resolver-rut/{rut}")
    public ResponseEntity<?> resolverEmailPorRut(@PathVariable String rut) {
        return usuarioRepository.findByRut(rut)
                .filter(u -> u.getEstado() != null && u.getEstado())
                .map(u -> ResponseEntity.ok(Map.of("email", u.getEmail(), "nombre", u.getNombre() != null ? u.getNombre() : "")))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "No existe un usuario activo con el RUT: " + rut)));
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

    // Login con Firebase: recibe el email del usuario autenticado por Firebase Auth
    // y retorna roles + token JWT interno para la app
    @PostMapping("/firebase-login")
    public ResponseEntity<?> firebaseLogin(@RequestBody Map<String, String> request) {
        try {
            String idToken = request.get("idToken");
            String email = request.get("email");
            
            if ((idToken == null || idToken.isBlank()) && (email == null || email.isBlank())) {
                return ResponseEntity
                        .status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "Se requiere idToken o email"));
            }

            // Extraer email del idToken de Firebase (decodificando el payload JWT)
            String emailResuelto = email;
            if (emailResuelto == null || emailResuelto.isBlank()) {
                emailResuelto = extraerEmailDeFirebaseToken(idToken);
            }

            LoginResponseDTO response = authService.firebaseLogin(emailResuelto);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "error", "Error de autenticación Firebase",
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
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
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
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_MEDICO', 'MEDICO', 'ROLE_ADMISION', 'ADMISION')")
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
