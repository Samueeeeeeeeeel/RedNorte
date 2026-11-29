package cl.duoc.rednorte.auth_service.service;

import cl.duoc.rednorte.auth_service.dto.LoginRequestDTO;
import cl.duoc.rednorte.auth_service.dto.LoginResponseDTO;
import cl.duoc.rednorte.auth_service.dto.RegistroRequestDTO;
import cl.duoc.rednorte.auth_service.model.Rol;
import cl.duoc.rednorte.auth_service.model.Usuario;
import cl.duoc.rednorte.auth_service.repository.RolRepository;
import cl.duoc.rednorte.auth_service.repository.UsuarioRepository;
import cl.duoc.rednorte.auth_service.security.JwtTokenProvider;
import cl.duoc.rednorte.paciente.model.Paciente;
import cl.duoc.rednorte.paciente.repository.PacienteRepository;
import cl.duoc.rednorte.service.FirebaseEventPublisher;
import cl.duoc.rednorte.triage.model.ListaEspera;
import cl.duoc.rednorte.triage.repository.ListaEsperaRepository;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.duoc.rednorte.auth_service.dto.UsuarioResponseDTO;
import cl.duoc.rednorte.auth_service.dto.UsuarioAdminUpdateDTO;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional
public class AuthService {

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private RolRepository rolRepository;

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private FirebaseEventPublisher firebaseEventPublisher;

    @Autowired
    private ListaEsperaRepository listaEsperaRepository;

    // Autentica al usuario (por email o RUT) y genera su token JWT
    public LoginResponseDTO login(LoginRequestDTO request) {
        String emailResuelto = resolverEmail(request);

        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(emailResuelto, request.getContrasena())
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);

        String token = jwtTokenProvider.generarToken(authentication);

        Set<String> roles = authentication.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .collect(Collectors.toSet());
        Usuario usuario = usuarioRepository.findByEmailAndEstadoTrue(emailResuelto)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado"));

        return new LoginResponseDTO(
                token,
                "Bearer",
                usuario.getIdUsuario(),
                usuario.getNombre(),
                usuario.getEmail(),
                roles,
                jwtTokenProvider.getExpiracionMs()
        );
    }

    // Login por Firebase: el frontend ya autenticó con Firebase Auth,
    // aquí solo buscamos el usuario por email y retornamos sus roles
    public LoginResponseDTO firebaseLogin(String email) {
        Usuario usuario = usuarioRepository.findByEmailAndEstadoTrue(email)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado o inactivo: " + email));

        Set<String> roles = usuario.getRoles().stream()
                .map(Rol::getNombreRol)
                .collect(Collectors.toSet());

        // Generamos un token JWT interno para las peticiones posteriores
        org.springframework.security.core.userdetails.User userDetails =
                new org.springframework.security.core.userdetails.User(
                        usuario.getEmail(),
                        "",
                        roles.stream()
                                .map(r -> new org.springframework.security.core.authority.SimpleGrantedAuthority(r))
                                .collect(Collectors.toList())
                );
        Authentication auth = new UsernamePasswordAuthenticationToken(
                userDetails, null, userDetails.getAuthorities());
        String token = jwtTokenProvider.generarToken(auth);

        return new LoginResponseDTO(
                token,
                "Bearer",
                usuario.getIdUsuario(),
                usuario.getNombre(),
                usuario.getEmail(),
                roles,
                jwtTokenProvider.getExpiracionMs()
        );
    }


    // Registra un nuevo usuario y crea su ficha médica asociada
    public String registrarPaciente(RegistroRequestDTO request) {
        if (usuarioRepository.existsByEmail(request.getEmail())) {
            throw new RuntimeException("El email ya está registrado: " + request.getEmail());
        }
        if (usuarioRepository.existsByRut(request.getRut())) {
            throw new RuntimeException("El RUT ya está registrado: " + request.getRut());
        }

        Usuario usuario = new Usuario();
        usuario.setRut(request.getRut());
        usuario.setNombre(request.getNombre());
        usuario.setEmail(request.getEmail());
        usuario.setContrasena(passwordEncoder.encode(request.getContrasena()));
        usuario.setEstado(true);

        Rol rolPaciente = rolRepository.findByNombreRol("ROLE_PACIENTE")
                .orElseGet(() -> {
                    Rol nuevoRol = new Rol();
                    nuevoRol.setNombreRol("ROLE_PACIENTE");
                    nuevoRol.setDescripcion("Paciente del sistema de toma de horas");
                    return rolRepository.save(nuevoRol);
                });

        Set<Rol> roles = new HashSet<>();
        roles.add(rolPaciente);
        usuario.setRoles(roles);

        Usuario usuarioGuardado = usuarioRepository.save(usuario);

        Paciente paciente = new Paciente();
        paciente.setUsuario(usuarioGuardado);
        paciente.setPrevision(request.getPrevision());
        paciente.setSexoBiologico(request.getSexoBiologico() != null && !request.getSexoBiologico().isBlank() ? request.getSexoBiologico() : "OTRO");
        
        if (request.getDatosClinicosSensibles() != null) {
            paciente.setDatosClinicosSensibles(request.getDatosClinicosSensibles());
        }
        
        pacienteRepository.save(paciente);

        // Ingresar automáticamente a la lista de espera de Triage
        ListaEspera itemTriage = ListaEspera.builder()
                .paciente(paciente)
                .especialidad("Medicina General")
                .nivelUrgencia("MEDIA") // Urgencia por defecto para evaluación de enfermería
                .estado("PENDIENTE")
                .motivoConsulta("Ingreso por registro en Admisión")
                .fechaIngreso(java.time.LocalDateTime.now())
                .build();
        listaEsperaRepository.save(itemTriage);

        // Notificar que se agregó un nuevo paciente para que las Enfermeras lo vean en su Dashboard
        firebaseEventPublisher.publishTriageUpdate();

        return "Paciente registrado exitosamente con ID: " + usuarioGuardado.getIdUsuario();
    }

    // Registra personal administrativo (ROLE_ADMIN, ROLE_MEDICO, ROLE_ADMISION, ROLE_ENFERMERA, ROLE_FARMACEUTICO)
    public String registrarUsuarioAdmin(RegistroRequestDTO request, String nombreRol) {
        if (usuarioRepository.existsByEmail(request.getEmail())) {
            throw new RuntimeException("El email ya está registrado: " + request.getEmail());
        }
        if (usuarioRepository.existsByRut(request.getRut())) {
            throw new RuntimeException("El RUT ya está registrado: " + request.getRut());
        }

        Usuario usuario = new Usuario();
        usuario.setRut(request.getRut());
        usuario.setNombre(request.getNombre());
        usuario.setEmail(request.getEmail());
        usuario.setContrasena(passwordEncoder.encode(request.getContrasena()));
        usuario.setEstado(true);
        if (request.getEspecialidad() != null && !request.getEspecialidad().isBlank()) {
            usuario.setEspecialidad(request.getEspecialidad().trim());
        } else if (nombreRol.contains("MEDICO")) {
            usuario.setEspecialidad("Medicina General");
        } else if (nombreRol.contains("FARMACEUTICO") || nombreRol.contains("FARMACIA")) {
            usuario.setEspecialidad("Farmacia Hospitalaria & Bodega");
        } else if (nombreRol.contains("ENFERMERA")) {
            usuario.setEspecialidad("Triage y Cuidados");
        }

        Rol rol = rolRepository.findByNombreRol(nombreRol)
                .orElseGet(() -> {
                    Rol nuevoRol = new Rol();
                    nuevoRol.setNombreRol(nombreRol);
                    nuevoRol.setDescripcion("Rol institucional: " + nombreRol);
                    return rolRepository.save(nuevoRol);
                });

        Set<Rol> roles = new HashSet<>();
        roles.add(rol);
        usuario.setRoles(roles);

        Usuario guardado = usuarioRepository.save(usuario);
        return "Usuario " + nombreRol + " registrado con ID: " + guardado.getIdUsuario();
    }

    // Verifica la validez del token (útil para comunicación interna entre microservicios)
    @Transactional(readOnly = true)
    public LoginResponseDTO validarToken(String token) {
        if (!jwtTokenProvider.validarToken(token)) {
            throw new RuntimeException("Token JWT inválido o expirado");
        }

        String email = jwtTokenProvider.getEmailDesdeToken(token);
        Usuario usuario = usuarioRepository.findByEmailAndEstadoTrue(email)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado o inactivo"));

        Set<String> roles = usuario.getRoles().stream()
                .map(Rol::getNombreRol)
                .collect(Collectors.toSet());

        return new LoginResponseDTO(
                token,
                "Bearer",
                usuario.getIdUsuario(),
                usuario.getNombre(),
                usuario.getEmail(),
                roles,
                jwtTokenProvider.getExpiracionMs()
        );
    }

    public void cambiarPassword(String email, cl.duoc.rednorte.auth_service.dto.CambioPasswordDTO dto) {
        if (dto.getContrasenaActual() == null || dto.getContrasenaActual().isBlank()) {
            throw new RuntimeException("Debe ingresar la contraseña actual");
        }
        if (dto.getNuevaContrasena() == null || dto.getNuevaContrasena().length() < 6) {
            throw new RuntimeException("La nueva contraseña debe tener al menos 6 caracteres");
        }

        Usuario usuario = usuarioRepository.findByEmailAndEstadoTrue(email)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado o inactivo"));

        if (!passwordEncoder.matches(dto.getContrasenaActual(), usuario.getContrasena())) {
            throw new RuntimeException("La contraseña actual ingresada es incorrecta");
        }

        usuario.setContrasena(passwordEncoder.encode(dto.getNuevaContrasena()));
        usuarioRepository.save(usuario);
    }

    private String resolverEmail(LoginRequestDTO request) {
        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            String candidate = request.getEmail().trim();
            if (candidate.contains("@")) {
                return candidate;
            }
            return usuarioRepository.findByRut(candidate)
                    .map(Usuario::getEmail)
                    .orElseThrow(() -> new RuntimeException("Credenciales inválidas"));
        }
        if (request.getRut() != null && !request.getRut().isBlank()) {
            return usuarioRepository.findByRut(request.getRut().trim())
                    .map(Usuario::getEmail)
                    .orElseThrow(() -> new RuntimeException(
                            "Credenciales inválidas"));
        }
        throw new RuntimeException("Debe proporcionar email o RUT para iniciar sesión");
    }

    // Lista usuarios filtrados opcionalmente por rol (ROLE_MEDICO, ROLE_ADMISION, ROLE_ENFERMERA, ROLE_FARMACEUTICO, ROLE_PACIENTE o todos)
    @Transactional(readOnly = true)
    public List<UsuarioResponseDTO> listarUsuarios(String rolFiltro) {
        List<Usuario> usuarios = usuarioRepository.findAll();
        return usuarios.stream()
                .filter(u -> {
                    if (rolFiltro == null || rolFiltro.isBlank() || rolFiltro.equalsIgnoreCase("TODOS")) {
                        return true;
                    }
                    return u.getRoles().stream()
                            .anyMatch(r -> r.getNombreRol().equalsIgnoreCase(rolFiltro) || 
                                           r.getNombreRol().equalsIgnoreCase("ROLE_" + rolFiltro) ||
                                           (rolFiltro.equalsIgnoreCase("MEDICO") && r.getNombreRol().contains("MEDICO")) ||
                                           (rolFiltro.equalsIgnoreCase("ADMISION") && r.getNombreRol().contains("ADMISION")) ||
                                           (rolFiltro.equalsIgnoreCase("ENFERMERA") && r.getNombreRol().contains("ENFERMERA")) ||
                                           (rolFiltro.equalsIgnoreCase("FARMACEUTICO") && (r.getNombreRol().contains("FARMACEUTICO") || r.getNombreRol().contains("FARMACIA"))) ||
                                           (rolFiltro.equalsIgnoreCase("PACIENTE") && r.getNombreRol().contains("PACIENTE")));
                })
                .map(u -> UsuarioResponseDTO.builder()
                        .idUsuario(u.getIdUsuario())
                        .rut(u.getRut())
                        .nombre(u.getNombre())
                        .email(u.getEmail())
                        .estado(u.getEstado())
                        .especialidad(u.getEspecialidad())
                        .roles(u.getRoles().stream().map(Rol::getNombreRol).collect(Collectors.toSet()))
                        .build())
                .collect(Collectors.toList());
    }

    public String activarUsuario(Long idUsuario) {
        Usuario usuario = usuarioRepository.findById(idUsuario)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado con ID: " + idUsuario));
        usuario.setEstado(true);
        usuarioRepository.save(usuario);
        return "Usuario " + usuario.getEmail() + " ha sido activado exitosamente.";
    }

    public String desactivarUsuario(Long idUsuario) {
        Usuario usuario = usuarioRepository.findById(idUsuario)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado con ID: " + idUsuario));
        usuario.setEstado(false);
        usuarioRepository.save(usuario);
        return "Usuario " + usuario.getEmail() + " ha sido bloqueado exitosamente.";
    }

    @Transactional
    public UsuarioResponseDTO actualizarUsuarioAdmin(Long idUsuario, UsuarioAdminUpdateDTO dto) {
        Usuario usuario = usuarioRepository.findById(idUsuario)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado con ID: " + idUsuario));

        if (dto.getEmail() != null && !dto.getEmail().isBlank() && !dto.getEmail().equalsIgnoreCase(usuario.getEmail())) {
            if (usuarioRepository.existsByEmail(dto.getEmail())) {
                throw new RuntimeException("El correo ya está en uso por otro usuario: " + dto.getEmail());
            }
            usuario.setEmail(dto.getEmail().trim());
        }

        if (dto.getNombre() != null && !dto.getNombre().isBlank()) {
            usuario.setNombre(dto.getNombre().trim());
        }

        if (dto.getEspecialidad() != null && !dto.getEspecialidad().isBlank()) {
            usuario.setEspecialidad(dto.getEspecialidad().trim());
        }

        if (dto.getNuevaContrasena() != null && !dto.getNuevaContrasena().isBlank()) {
            if (dto.getNuevaContrasena().length() < 6) {
                throw new RuntimeException("La nueva contraseña debe tener al menos 6 caracteres");
            }
            usuario.setContrasena(passwordEncoder.encode(dto.getNuevaContrasena().trim()));
        }

        Usuario guardado = usuarioRepository.save(usuario);

        return UsuarioResponseDTO.builder()
                .idUsuario(guardado.getIdUsuario())
                .rut(guardado.getRut())
                .nombre(guardado.getNombre())
                .email(guardado.getEmail())
                .estado(guardado.getEstado())
                .especialidad(guardado.getEspecialidad())
                .roles(guardado.getRoles().stream().map(Rol::getNombreRol).collect(Collectors.toSet()))
                .build();
    }
}
