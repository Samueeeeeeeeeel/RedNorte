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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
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
    private cl.duoc.rednorte.farmacia.repository.InventarioFarmaciaRepository inventarioFarmaciaRepository;

    @Autowired
    private cl.duoc.rednorte.farmacia.repository.DispensacionRecetaRepository dispensacionRecetaRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Value("${app.superuser.emails:admin@rednorte.cl}")
    private String superuserEmailsConfig;

    @Value("${app.superuser.patient-seeds:}")
    private String superuserPatientSeedsConfig;

    @Override
    @Transactional
    public void run(String... args) {
        log.info("Iniciando Datos — auth-service");

        Rol rolAdmin = crearRolSiNoExiste("ROLE_ADMIN", "Administrador del sistema");
        Rol rolMedico = crearRolSiNoExiste("ROLE_MEDICO", "Médico o profesional de salud");
        Rol rolAdmision = crearRolSiNoExiste("ROLE_ADMISION", "Personal de admisión y recepción");
        Rol rolPaciente = crearRolSiNoExiste("ROLE_PACIENTE", "Paciente del sistema de toma de horas");
        Rol rolEnfermera = crearRolSiNoExiste("ROLE_ENFERMERA", "Enfermera / TENS — evalúa triage y deriva a médico");
        Rol rolFarmacia = crearRolSiNoExiste("ROLE_FARMACEUTICO", "Químico Farmacéutico / Despacho de Medicamentos y Bodega");
        Rol rolLaboratorio = crearRolSiNoExiste("ROLE_LABORATORIO", "Tecnólogo Médico / Bioquímico — Laboratorio Clínico y Banco de Sangre");

        crearAdminSiNoExiste(rolAdmin);
        crearMedicosSiNoExisten(rolMedico);
        crearAdmisionSiNoExiste(rolAdmision);
        crearEnfermeraSiNoExiste(rolEnfermera);
        crearFarmaciaSiNoExiste(rolFarmacia);
        crearLaboratorioSiNoExiste(rolLaboratorio);
        sembrarInventarioFarmaciaInicial();
        asignarRolFarmaciaASuperusuarios(rolFarmacia);
        asignarRolLaboratorioASuperusuarios(rolLaboratorio);
        sincronizarSuperusuariosComoPacientes(List.of(rolAdmin, rolMedico, rolAdmision, rolEnfermera, rolFarmacia, rolLaboratorio, rolPaciente));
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

    private void crearFarmaciaSiNoExiste(Rol rolFarmacia) {
        String email = "farmacia@rednorte.cl";
        if (usuarioRepository.existsByEmail(email)) {
            log.info("  [USUARIO YA EXISTE]  {}", email);
            return;
        }

        Usuario farmaciaUsuario = new Usuario();
        farmaciaUsuario.setRut("19888777-6");
        farmaciaUsuario.setNombre("Q.F. Carlos Valenzuela");
        farmaciaUsuario.setEmail(email);
        farmaciaUsuario.setContrasena(passwordEncoder.encode("Farmacia2026!"));
        farmaciaUsuario.setEstado(true);

        Set<Rol> roles = new HashSet<>();
        roles.add(rolFarmacia);
        farmaciaUsuario.setRoles(roles);

        usuarioRepository.save(farmaciaUsuario);
        log.info("  [USUARIO CREADO]  {} (contraseña cifrada) — Rol: ROLE_FARMACEUTICO", email);
    }

    private void crearLaboratorioSiNoExiste(Rol rolLaboratorio) {
        String email = "lab@rednorte.cl";
        String rut = "16890123-K";
        Usuario labUsuario = usuarioRepository.findByEmail(email)
                .or(() -> usuarioRepository.findByRut(rut))
                .orElseGet(Usuario::new);

        labUsuario.setRut(rut);
        labUsuario.setNombre("TM. Claudia Morales Valenzuela");
        labUsuario.setEmail(email);
        labUsuario.setContrasena(passwordEncoder.encode("Lab2026!*"));
        labUsuario.setEstado(true);
        labUsuario.setEspecialidad("Laboratorio Clínico y Bioquímica");

        Set<Rol> roles = labUsuario.getRoles() != null ? labUsuario.getRoles() : new HashSet<>();
        roles.add(rolLaboratorio);
        labUsuario.setRoles(roles);

        usuarioRepository.save(labUsuario);
        log.info("  🧪 [USUARIO TECNÓLOGO MÉDICO SINCRONIZADO] {} ({}) — Rol: ROLE_LABORATORIO", labUsuario.getNombre(), email);
    }

    private void asignarRolLaboratorioASuperusuarios(Rol rolLaboratorio) {
        Arrays.stream(superuserEmailsConfig.split(","))
                .map(String::trim)
                .filter(email -> !email.isEmpty())
                .forEach(email -> usuarioRepository.findByEmail(email).ifPresent(u -> {
                    if (u.getRoles().stream().noneMatch(r -> "ROLE_LABORATORIO".equals(r.getNombreRol()))) {
                        u.getRoles().add(rolLaboratorio);
                        usuarioRepository.save(u);
                        log.info("  [ROL LABORATORIO ASIGNADO A SUPERUSUARIO] {}", email);
                    }
                }));
    }

    private void sembrarInventarioFarmaciaInicial() {
        List<cl.duoc.rednorte.farmacia.model.InventarioFarmacia> items = List.of(
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-001")
                .principioActivo("Paracetamol")
                .presentacion("Comprimidos")
                .concentracion("500 mg")
                .stockActual(150)
                .stockMinimo(25)
                .ubicacionBodega("Estante A-1")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-002")
                .principioActivo("Ibuprofeno")
                .presentacion("Comprimidos Recubiertos")
                .concentracion("400 mg")
                .stockActual(120)
                .stockMinimo(20)
                .ubicacionBodega("Estante A-2")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-003")
                .principioActivo("Amoxicilina")
                .presentacion("Cápsulas")
                .concentracion("500 mg")
                .stockActual(85)
                .stockMinimo(15)
                .ubicacionBodega("Estante B-1")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-004")
                .principioActivo("Ketorolaco")
                .presentacion("Comprimidos Sublinguales")
                .concentracion("10 mg")
                .stockActual(60)
                .stockMinimo(15)
                .ubicacionBodega("Estante B-2")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-005")
                .principioActivo("Losartán")
                .presentacion("Comprimidos")
                .concentracion("50 mg")
                .stockActual(90)
                .stockMinimo(20)
                .ubicacionBodega("Estante C-1")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-006")
                .principioActivo("Salbutamol")
                .presentacion("Aerosol Inhalador")
                .concentracion("100 mcg / dosis")
                .stockActual(45)
                .stockMinimo(10)
                .ubicacionBodega("Estante C-2")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-007")
                .principioActivo("Metformina")
                .presentacion("Comprimidos")
                .concentracion("850 mg")
                .stockActual(110)
                .stockMinimo(25)
                .ubicacionBodega("Estante D-1")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-008")
                .principioActivo("Omeprazol")
                .presentacion("Cápsulas con microgránulos")
                .concentracion("20 mg")
                .stockActual(140)
                .stockMinimo(30)
                .ubicacionBodega("Estante D-2")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-009")
                .principioActivo("Enalapril")
                .presentacion("Comprimidos")
                .concentracion("10 mg")
                .stockActual(100)
                .stockMinimo(20)
                .ubicacionBodega("Estante E-1")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-010")
                .principioActivo("Atorvastatina")
                .presentacion("Comprimidos")
                .concentracion("20 mg")
                .stockActual(80)
                .stockMinimo(15)
                .ubicacionBodega("Estante E-2")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-011")
                .principioActivo("Levotiroxina")
                .presentacion("Comprimidos")
                .concentracion("100 mcg")
                .stockActual(75)
                .stockMinimo(15)
                .ubicacionBodega("Estante F-1")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-012")
                .principioActivo("Hidroclorotiazida")
                .presentacion("Comprimidos")
                .concentracion("25 mg")
                .stockActual(95)
                .stockMinimo(20)
                .ubicacionBodega("Estante F-2")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-013")
                .principioActivo("Aspirina (Ácido Acetilsalicílico)")
                .presentacion("Comprimidos")
                .concentracion("100 mg")
                .stockActual(130)
                .stockMinimo(25)
                .ubicacionBodega("Estante G-1")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-014")
                .principioActivo("Sertralina")
                .presentacion("Comprimidos")
                .concentracion("50 mg")
                .stockActual(70)
                .stockMinimo(15)
                .ubicacionBodega("Estante G-2")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-015")
                .principioActivo("Clonazepam")
                .presentacion("Comprimidos")
                .concentracion("2 mg")
                .stockActual(50)
                .stockMinimo(10)
                .ubicacionBodega("Estante H-1 (Controlado)")
                .build(),
            cl.duoc.rednorte.farmacia.model.InventarioFarmacia.builder()
                .codigo("MED-016")
                .principioActivo("Amlodipino")
                .presentacion("Comprimidos")
                .concentracion("5 mg")
                .stockActual(85)
                .stockMinimo(20)
                .ubicacionBodega("Estante H-2")
                .build()
        );

        for (var item : items) {
            if (inventarioFarmaciaRepository.findByCodigo(item.getCodigo()).isEmpty()) {
                inventarioFarmaciaRepository.save(item);
            }
        }
        log.info("  [INVENTARIO FARMACIA SEED VERIFICADO]  {} medicamentos disponibles en Bodega", inventarioFarmaciaRepository.count());
    }

    private void asignarRolFarmaciaASuperusuarios(Rol rolFarmacia) {
        Arrays.stream(superuserEmailsConfig.split(","))
                .map(String::trim)
                .filter(email -> !email.isEmpty() && !"admin@rednorte.cl".equalsIgnoreCase(email))
                .forEach(email -> usuarioRepository.findByEmail(email).ifPresent(u -> {
                    if (u.getRoles().stream().noneMatch(r -> "ROLE_FARMACEUTICO".equals(r.getNombreRol()))) {
                        u.getRoles().add(rolFarmacia);
                        usuarioRepository.save(u);
                        log.info("  [ROL FARMACEUTICO ASIGNADO A SUPERUSUARIO] {}", email);
                    }
                }));
    }

    private void sincronizarSuperusuariosComoPacientes(List<Rol> todosLosRoles) {
        if (superuserPatientSeedsConfig == null || superuserPatientSeedsConfig.isBlank()) {
            return;
        }
        record SuperuserPatientSeed(String email, String rut, String nombre, String prevision, String sexo, String grupoSanguineo, List<String> alergias, List<String> cronicas) {}

        List<SuperuserPatientSeed> seeds = new ArrayList<>();
        for (String entry : superuserPatientSeedsConfig.split(";")) {
            String[] parts = entry.trim().split("\\|");
            if (parts.length >= 6) {
                seeds.add(new SuperuserPatientSeed(
                        parts[0].trim(), parts[1].trim(), parts[2].trim(),
                        parts[3].trim(), parts[4].trim(), parts[5].trim(),
                        List.of(), List.of()
                ));
            }
        }

        for (SuperuserPatientSeed seed : seeds) {
            Usuario u = usuarioRepository.findByEmail(seed.email()).orElseGet(() -> {
                Usuario nuevo = new Usuario();
                nuevo.setEmail(seed.email());
                nuevo.setRut(seed.rut());
                nuevo.setNombre(seed.nombre());
                nuevo.setEstado(true);
                return nuevo;
            });

            u.setRut(seed.rut());
            u.setNombre(seed.nombre());
            u.setContrasena(passwordEncoder.encode("Admin1234!"));
            u.setEstado(true);
            u.setEspecialidad("Medicina General");

            if (u.getRoles() == null) {
                u.setRoles(new HashSet<>());
            }
            u.getRoles().addAll(todosLosRoles);
            final Usuario usuarioFinal = usuarioRepository.save(u);

            Paciente paciente = pacienteRepository.findByUsuario_IdUsuario(usuarioFinal.getIdUsuario()).orElseGet(() -> {
                Paciente p = new Paciente();
                p.setUsuario(usuarioFinal);
                return p;
            });

            paciente.setPrevision(seed.prevision());
            paciente.setSexoBiologico(seed.sexo());

            DatosClinicos datos = paciente.getDatosClinicosSensibles() != null ? paciente.getDatosClinicosSensibles() : new DatosClinicos();
            datos.setGrupoSanguineo(seed.grupoSanguineo());
            datos.setAlergias(seed.alergias());
            datos.setEnfermedadesCronicas(seed.cronicas());
            datos.setPesoKg(76.5);
            datos.setAlturaCm(178.0);
            paciente.setDatosClinicosSensibles(datos);

            Paciente pacienteGuardado = pacienteRepository.save(paciente);

            // Sembrar atenciones realistas si no existen
            if (listaEsperaRepository.findByPaciente_Usuario_RutOrderByFechaIngresoDesc(u.getRut()).isEmpty()) {
                // 1) Atención con Receta Médica en Farmacia
                cl.duoc.rednorte.triage.model.ListaEspera atencion1 = cl.duoc.rednorte.triage.model.ListaEspera.builder()
                    .paciente(pacienteGuardado)
                    .especialidad("Medicina de Urgencia")
                    .nivelUrgencia("MEDIA")
                    .estado("ATENDIDO")
                    .motivoConsulta("Crisis broncoobstructiva y tos persistente de 48 hrs")
                    .observaciones("Paciente evaluado en Box 2. Prescripción: Salbutamol 100 mcg (2 puff c/6h), Paracetamol 500 mg (1 comp c/8h). Buena respuesta.")
                    .diagnostico("[J45] Asma Bronquial en Crisis Leve-Moderada")
                    .medicoTratante("Dr. Juan Pérez")
                    .fechaIngreso(java.time.LocalDateTime.now().minusDays(3).minusHours(2))
                    .fechaAtencion(java.time.LocalDateTime.now().minusDays(3).minusHours(1))
                    .fechaAlta(java.time.LocalDateTime.now().minusDays(3))
                    .build();

                cl.duoc.rednorte.triage.model.ListaEspera guardada1 = listaEsperaRepository.save(atencion1);

                dispensacionRecetaRepository.save(cl.duoc.rednorte.farmacia.model.DispensacionReceta.builder()
                    .idListaEspera(guardada1.getIdListaEspera())
                    .rutPaciente(u.getRut())
                    .nombrePaciente(u.getNombre())
                    .emailPaciente(u.getEmail())
                    .medicoTratante("Dr. Juan Pérez")
                    .diagnostico("[J45] Asma Bronquial en Crisis Leve-Moderada")
                    .farmacosDetalle("[{\"principioActivo\":\"Salbutamol 100 mcg\",\"dosis\":\"2 puff\",\"frecuencia\":\"Cada 6 horas por 5 días\"},{\"principioActivo\":\"Paracetamol 500 mg\",\"dosis\":\"1 comprimido\",\"frecuencia\":\"Cada 8 horas en caso de dolor o fiebre\"}]")
                    .indicaciones("Reposo relativo por 48 horas. Hidratación abundante. Evitar alérgenos ambientales.")
                    .estado("ENTREGADO")
                    .fechaEmision(java.time.LocalDateTime.now().minusDays(3))
                    .fechaEntrega(java.time.LocalDateTime.now().minusDays(3))
                    .despachadoPor("Q.F. Carlos Valenzuela")
                    .build()
                );

                // 2) Atención sin Medicamentos (Epicrisis oficial de alta médica pura)
                cl.duoc.rednorte.triage.model.ListaEspera atencion2 = cl.duoc.rednorte.triage.model.ListaEspera.builder()
                    .paciente(pacienteGuardado)
                    .especialidad("Traumatología")
                    .nivelUrgencia("BAJA")
                    .estado("ATENDIDO")
                    .motivoConsulta("Contusión en muñeca derecha tras caída a nivel")
                    .observaciones("Radiografía de muñeca sin signos de fractura ni luxación. Inmovilización con vendaje elástico.")
                    .diagnostico("[S60.2] Contusión de muñeca y de la mano")
                    .medicoTratante("Dr. Fernando Castro")
                    .fechaIngreso(java.time.LocalDateTime.now().minusDays(10).minusHours(3))
                    .fechaAtencion(java.time.LocalDateTime.now().minusDays(10).minusHours(2))
                    .fechaAlta(java.time.LocalDateTime.now().minusDays(10))
                    .build();

                listaEsperaRepository.save(atencion2);
            }

            log.info("  [SUPERUSUARIO SINCRONIZADO COMO PACIENTE] {} ({}) con ficha y atenciones históricas", seed.nombre(), seed.email());
        }
    }
}

