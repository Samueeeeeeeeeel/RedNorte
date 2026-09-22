package cl.duoc.rednorte.auth_service.config;

import cl.duoc.rednorte.auth_service.model.Rol;
import cl.duoc.rednorte.auth_service.model.Usuario;
import cl.duoc.rednorte.auth_service.repository.RolRepository;
import cl.duoc.rednorte.auth_service.repository.UsuarioRepository;
import cl.duoc.rednorte.datos_clinicos.model.DatosClinicos;
import cl.duoc.rednorte.paciente.model.Paciente;
import cl.duoc.rednorte.paciente.repository.PacienteRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// Inicializador de datos: Crea roles y usuarios semilla al arrancar la aplicación
@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    @Autowired
    private RolRepository rolRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private cl.duoc.rednorte.triage.repository.ListaEsperaRepository listaEsperaRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(String... args) {
        log.info("Iniciando Datos — auth-service");

        Rol rolAdmin = crearRolSiNoExiste("ROLE_ADMIN", "Administrador del sistema");
        Rol rolMedico = crearRolSiNoExiste("ROLE_MEDICO", "Médico o profesional de salud");
        Rol rolAdmision = crearRolSiNoExiste("ROLE_ADMISION", "Personal de admisión y recepción");
        Rol rolPaciente = crearRolSiNoExiste("ROLE_PACIENTE", "Paciente del sistema de toma de horas");
        Rol rolEnfermera = crearRolSiNoExiste("ROLE_ENFERMERA", "Enfermera / TENS — evalúa triage y deriva a médico");

        crearAdminSiNoExiste(rolAdmin);
        crearMedicosSiNoExisten(rolMedico);
        crearAdmisionSiNoExiste(rolAdmision);
        crearEnfermeraSiNoExiste(rolEnfermera);
        eliminarPacientesPrecargados();
        actualizarSexoPacientesExistentes();
        actualizarEspecialidadMedicosExistentes();

        log.info("Datos Iniciados exitosamente");
    }

    private void actualizarEspecialidadMedicosExistentes() {
        usuarioRepository.findAll().forEach(u -> {
            boolean esMedico = u.getRoles().stream().anyMatch(r -> r.getNombreRol().contains("MEDICO"));
            if (esMedico && (u.getEspecialidad() == null || u.getEspecialidad().isBlank())) {
                u.setEspecialidad("Medicina General");
                usuarioRepository.save(u);
                log.info("  [ESPECIALIDAD ASIGNADA A MEDICO EXISTENTE] {} -> Medicina General", u.getEmail());
            }
        });
    }

    private void actualizarSexoPacientesExistentes() {
        pacienteRepository.findAll().forEach(p -> {
            if (p.getSexoBiologico() == null || p.getSexoBiologico().isBlank()) {
                if (p.getUsuario() != null && "11111111-1".equals(p.getUsuario().getRut())) {
                    p.setSexoBiologico("FEMENINO");
                } else {
                    p.setSexoBiologico("MASCULINO");
                }
                pacienteRepository.save(p);
            }
        });
    }

    private void eliminarPacientesPrecargados() {
        List.of("11111111-1", "22222222-2").forEach(rut ->
            usuarioRepository.findByRut(rut).ifPresent(usuario -> {
                pacienteRepository.findByUsuario_IdUsuario(usuario.getIdUsuario()).ifPresent(paciente -> {
                    listaEsperaRepository.deleteByPaciente(paciente);
                    pacienteRepository.delete(paciente);
                });
                usuario.getRoles().clear();
                usuarioRepository.save(usuario);
                usuarioRepository.delete(usuario);
                log.info("  [PACIENTE PRECARGADO ELIMINADO]  {}", rut);
            })
        );
    }

    private Rol crearRolSiNoExiste(String nombre, String descripcion) {
        return rolRepository.findByNombreRol(nombre).orElseGet(() -> {
            Rol rol = new Rol();
            rol.setNombreRol(nombre);
            rol.setDescripcion(descripcion);
            Rol guardado = rolRepository.save(rol);
            log.info("  [ROL CREADO]  {}", nombre);
            return guardado;
        });
    }

    // Crea o sincroniza el usuario administrador por defecto
    private void crearAdminSiNoExiste(Rol rolAdmin) {
        String rut = "12345678-9";
        String email = "admin@rednorte.cl";
        Usuario admin = usuarioRepository.findByRut(rut)
                .or(() -> usuarioRepository.findByEmail(email))
                .orElseGet(Usuario::new);
        admin.setRut(rut);
        admin.setNombre("Administrador Sistema");
        admin.setEmail(email);
        admin.setContrasena(passwordEncoder.encode("Admin1234!"));
        admin.setEstado(true);

        Set<Rol> roles = admin.getRoles() != null ? admin.getRoles() : new HashSet<>();
        roles.add(rolAdmin);
        admin.setRoles(roles);

        usuarioRepository.save(admin);
        log.info("  [USUARIO ADMIN SINCRONIZADO]  {} - {}", rut, email);
    }

    // Crea o sincroniza usuarios médicos por especialidad
    private void crearMedicosSiNoExisten(Rol rolMedico) {
        record MedicoSeed(String rut, String nombre, String email, String password, String especialidad) {}
        
        List<MedicoSeed> medicos = List.of(
            new MedicoSeed("98765432-1", "Dr. Juan Pérez", "medico@rednorte.cl", "Medico1234!", "Medicina General"),
            new MedicoSeed("15444333-2", "Dr. Roberto Silva", "roberto.silva@rednorte.cl", "Medico1234!", "Cardiología, Medicina Interna"),
            new MedicoSeed("14555666-7", "Dra. María Paz Morales", "maria.paz@rednorte.cl", "Medico1234!", "Pediatría, Medicina General"),
            new MedicoSeed("13777888-9", "Dr. Fernando Castro", "fernando.castro@rednorte.cl", "Medico1234!", "Traumatología, Cirugía General")
        );

        for (MedicoSeed m : medicos) {
            Usuario medico = usuarioRepository.findByEmail(m.email())
                .or(() -> usuarioRepository.findByRut(m.rut()))
                .orElseGet(Usuario::new);
            medico.setRut(m.rut());
            medico.setNombre(m.nombre());
            medico.setEmail(m.email());
            medico.setContrasena(passwordEncoder.encode(m.password()));
            medico.setEstado(true);
            medico.setEspecialidad(m.especialidad());

            Set<Rol> roles = medico.getRoles() != null ? medico.getRoles() : new HashSet<>();
            roles.add(rolMedico);
            medico.setRoles(roles);

            usuarioRepository.save(medico);
            log.info("  [MEDICO SINCRONIZADO] {} - {}", m.nombre(), m.email());
        }
    }

    // Crea o sincroniza usuario de enfermería (TENS / Enfermera)
    private void crearEnfermeraSiNoExiste(Rol rolEnfermera) {
        String email = "enfermera@rednorte.cl";
        Usuario enfermera = usuarioRepository.findByEmail(email)
            .or(() -> usuarioRepository.findByRut("16987654-3"))
            .orElseGet(Usuario::new);
        enfermera.setRut("16987654-3");
        enfermera.setNombre("Enfermera Central");
        enfermera.setEmail(email);
        enfermera.setContrasena(passwordEncoder.encode("Enfermera1234!"));
        enfermera.setEstado(true);

        Set<Rol> roles = enfermera.getRoles() != null ? enfermera.getRoles() : new HashSet<>();
        roles.add(rolEnfermera);
        enfermera.setRoles(roles);

        usuarioRepository.save(enfermera);
        log.info("  [ENFERMERA SINCRONIZADA]  {}", email);
    }

    // Crea o sincroniza usuario de admisión
    private void crearAdmisionSiNoExiste(Rol rolAdmision) {
        String email = "admision@rednorte.cl";
        Usuario admision = usuarioRepository.findByEmail(email)
            .or(() -> usuarioRepository.findByRut("18765432-1"))
            .orElseGet(Usuario::new);
        admision.setRut("18765432-1");
        admision.setNombre("Recepcionista Central");
        admision.setEmail(email);
        admision.setContrasena(passwordEncoder.encode("Admision1234!"));
        admision.setEstado(true);

        Set<Rol> roles = admision.getRoles() != null ? admision.getRoles() : new HashSet<>();
        roles.add(rolAdmision);
        admision.setRoles(roles);

        usuarioRepository.save(admision);
        log.info("  [ADMISION SINCRONIZADO]  {}", email);
    }

    // Crea un paciente de prueba con su ficha clínica
    private void crearPacienteSiNoExiste(Rol rolPaciente) {
        String email = "paciente@rednorte.cl";
        if (usuarioRepository.existsByEmail(email)) {
            log.info("  [USUARIO YA EXISTE]  {}", email);
            return;
        }

        Usuario pacienteUsuario = new Usuario();
        pacienteUsuario.setRut("11111111-1");
        pacienteUsuario.setNombre("María González");
        pacienteUsuario.setEmail(email);
        pacienteUsuario.setContrasena(passwordEncoder.encode("Paciente1234!"));
        pacienteUsuario.setEstado(true);

        Set<Rol> roles = new HashSet<>();
        roles.add(rolPaciente);
        pacienteUsuario.setRoles(roles);

        Usuario usuarioGuardado = usuarioRepository.save(pacienteUsuario);

        Paciente ficha = new Paciente();
        ficha.setUsuario(usuarioGuardado);
        ficha.setPrevision("FONASA");
        ficha.setSexoBiologico("FEMENINO");

        DatosClinicos datosClinicos = new DatosClinicos();
        datosClinicos.setGrupoSanguineo("O+");
        datosClinicos.setAlergias(List.of("penicilina"));
        datosClinicos.setEnfermedadesCronicas(new ArrayList<>());
        datosClinicos.setPesoKg(65.5);
        datosClinicos.setAlturaCm(168.0);
        ficha.setDatosClinicosSensibles(datosClinicos);

        pacienteRepository.save(ficha);

        log.info("  [USUARIO + FICHA CREADOS]  {} (contraseña cifrada)", email);
    }

    // Crea un segundo paciente de prueba
    private void crearPaciente2SiNoExiste(Rol rolPaciente) {
        String email = "paciente2@rednorte.cl";
        if (usuarioRepository.existsByEmail(email)) {
            log.info("  [USUARIO YA EXISTE]  {}", email);
            return;
        }

        Usuario pacienteUsuario = new Usuario();
        pacienteUsuario.setRut("22222222-2");
        pacienteUsuario.setNombre("Pedro Soto");
        pacienteUsuario.setEmail(email);
        pacienteUsuario.setContrasena(passwordEncoder.encode("Paciente1234!"));
        pacienteUsuario.setEstado(true);

        Set<Rol> roles = new HashSet<>();
        roles.add(rolPaciente);
        pacienteUsuario.setRoles(roles);

        Usuario usuarioGuardado = usuarioRepository.save(pacienteUsuario);

        Paciente ficha = new Paciente();
        ficha.setUsuario(usuarioGuardado);
        ficha.setPrevision("ISAPRE");
        ficha.setSexoBiologico("MASCULINO");

        DatosClinicos datosClinicos = new DatosClinicos();
        datosClinicos.setGrupoSanguineo("A+");
        datosClinicos.setAlergias(new ArrayList<>());
        datosClinicos.setEnfermedadesCronicas(List.of("hipertension"));
        datosClinicos.setPesoKg(82.0);
        datosClinicos.setAlturaCm(175.5);
        ficha.setDatosClinicosSensibles(datosClinicos);

        pacienteRepository.save(ficha);

        log.info("  [USUARIO + FICHA CREADOS]  {} (contraseña cifrada)", email);
    }

    private void sembrarTriageInicial() {
        if (listaEsperaRepository.count() > 0) {
            return;
        }

        usuarioRepository.findByRut("11111111-1").ifPresent(usr -> {
            pacienteRepository.findByUsuario_IdUsuario(usr.getIdUsuario()).ifPresent(paciente -> {
                cl.duoc.rednorte.triage.model.ListaEspera l1 = cl.duoc.rednorte.triage.model.ListaEspera.builder()
                        .paciente(paciente)
                        .especialidad("Cardiología")
                        .nivelUrgencia("ALTA")
                        .estado("PENDIENTE")
                        .motivoConsulta("Dolor torácico opresivo y dificultad respiratoria moderada")
                        .fechaIngreso(java.time.LocalDateTime.now().minusMinutes(45))
                        .build();
                listaEsperaRepository.save(l1);
            });
        });

        usuarioRepository.findByRut("22222222-2").ifPresent(usr -> {
            pacienteRepository.findByUsuario_IdUsuario(usr.getIdUsuario()).ifPresent(paciente -> {
                cl.duoc.rednorte.triage.model.ListaEspera l2 = cl.duoc.rednorte.triage.model.ListaEspera.builder()
                        .paciente(paciente)
                        .especialidad("Medicina Interna")
                        .nivelUrgencia("MEDIA")
                        .estado("PENDIENTE")
                        .motivoConsulta("Control por descompensación de presión arterial y cefalea")
                        .fechaIngreso(java.time.LocalDateTime.now().minusMinutes(25))
                        .build();
                listaEsperaRepository.save(l2);
            });
        });

        log.info("  [TRIAGE SEED CREADO]  2 registros iniciales en Lista de Espera");
    }
}

