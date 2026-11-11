package cl.duoc.rednorte.streaming.service;

import cl.duoc.rednorte.auth_service.model.Usuario;
import cl.duoc.rednorte.auth_service.repository.UsuarioRepository;
import cl.duoc.rednorte.config.RabbitStreamConfig;
import cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO;
import cl.duoc.rednorte.streaming.dto.MetricasSaturacionDTO;
import cl.duoc.rednorte.streaming.dto.MetricasSaturacionDTO.BoxEstadoDTO;
import cl.duoc.rednorte.streaming.dto.MetricasSaturacionDTO.CapacidadBoxesDTO;
import cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario;
import cl.duoc.rednorte.triage.model.ListaEspera;
import cl.duoc.rednorte.triage.repository.ListaEsperaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rabbitmq.stream.Consumer;
import com.rabbitmq.stream.Environment;
import com.rabbitmq.stream.OffsetSpecification;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class HospitalMetricsAggregatorService {

    private static final Logger log = LoggerFactory.getLogger(HospitalMetricsAggregatorService.class);

    @Autowired
    private Environment streamEnv;

    @Autowired
    private SimpMessagingTemplate wsTemplate;

    @Autowired
    private ListaEsperaRepository listaEsperaRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    private final ObjectMapper objectMapper;
    private Consumer hospitalStreamConsumer;

    // ── Estado en Memoria (Proyecciones Streaming sincronizadas con usuarios reales) ──
    private final Map<String, BoxEstadoDTO> estadoBoxes = new LinkedHashMap<>();
    private final Map<String, BoxEstadoDTO> evaluacionesTriageActivas = new ConcurrentHashMap<>();
    private final Map<String, MedicoTurnoBoxDTO> medicosEnBox = new ConcurrentHashMap<>();
    private final List<EventoHospitalarioDTO> ventanaEventos = new CopyOnWriteArrayList<>();
    private final List<EventoHospitalarioDTO> ultimosEventosLog = new CopyOnWriteArrayList<>();
    private final Map<String, List<Double>> tiemposEsperaPorCategoria = new ConcurrentHashMap<>();
    private final Set<String> eventosProcesadosIds = Collections.synchronizedSet(new HashSet<>());
    private final AtomicLong totalEventosProcesados = new AtomicLong(0);

    private volatile int esperaC1 = 0;
    private volatile int esperaC2 = 0;
    private volatile int esperaC3 = 0;
    private volatile int esperaC4 = 0;
    private volatile int alertasPanicoActivas = 0;

    public HospitalMetricsAggregatorService() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
    }

    @PostConstruct
    public void inicializarMotorProyecciones() {
        inicializarGrilla20Boxes();
        inicializarTiemposBase();
        limpiarAsignacionesAutomaticasDrJuanPerez();
        sincronizarConTriageReal();

        try {
            // OffsetSpecification.first() -> Reconstruye el historial de eventos desde el inicio del Append-Only Log
            this.hospitalStreamConsumer = streamEnv.consumerBuilder()
                    .stream(RabbitStreamConfig.STREAM_HOSPITAL_EVENTOS)
                    .offset(OffsetSpecification.first())
                    .messageHandler((context, message) -> {
                        try {
                            byte[] body = message.getBodyAsBinary();
                            EventoHospitalarioDTO evento = objectMapper.readValue(body, EventoHospitalarioDTO.class);
                            long offset = context.offset();
                            log.info("📊 [STREAM PROJECTION ENGINE | Offset={}] Evento {} -> Paciente: {}",
                                    offset, evento.getTipoEvento(), evento.getNombrePaciente());
                            java.util.concurrent.CompletableFuture.runAsync(() -> {
                                procesarEventoEnMemoria(evento);
                                difundirMetricasConsolidadas();
                            });
                        } catch (Exception ex) {
                            log.debug("Error leyendo evento hospitalario: {}", ex.getMessage());
                        }
                    })
                    .build();
            log.info("✅ Motor de Proyecciones en Streaming (Propuesta 3) suscrito con OffsetSpecification.first()");
        } catch (Exception e) {
            log.warn("⚠️ Motor de Proyecciones operando en memoria reactiva local (Stream 5552 pendiente): {}", e.getMessage());
        }
    }

    @PreDestroy
    public void detenerConsumidor() {
        try {
            if (hospitalStreamConsumer != null) {
                hospitalStreamConsumer.close();
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Inicializa las 20 unidades hospitalarias distribuidas en las 7 categorías reales de Urgencias:
     * - 2 Boxes de Evaluación de Enfermería (Triage): BOX-TRIAGE-01..02
     * - 2 Boxes de Reanimación (Shock Room): BOX-REAN-01..02
     * - 4 Boxes de Urgencia Adulto: BOX-ADULTO-01..04
     * - 3 Boxes de Urgencia Infantil: BOX-INFANTIL-01..03
     * - 3 Boxes de Procedimientos / Curaciones: BOX-PROC-01..03
     * - 3 Boxes de Consulta Rápida: BOX-RAPIDA-01..03
     * - 3 Boxes Generales: BOX-GEN-01..03
     */
    private synchronized void inicializarGrilla20Boxes() {
        estadoBoxes.clear();

        // 1. Boxes de Evaluación de Enfermería (Triage) - 2 Unidades
        for (int i = 1; i <= 2; i++) {
            String boxId = String.format("BOX-TRIAGE-%02d", i);
            estadoBoxes.put(boxId, BoxEstadoDTO.builder()
                    .boxId(boxId)
                    .tipo("TRIAGE_ENFERMERIA")
                    .nombreTipo("Box Evaluación Enfermería")
                    .ocupado(false)
                    .build());
        }

        // 2. Boxes de Reanimación (Shock Room) - 2 Unidades
        for (int i = 1; i <= 2; i++) {
            String boxId = String.format("BOX-REAN-%02d", i);
            estadoBoxes.put(boxId, BoxEstadoDTO.builder()
                    .boxId(boxId)
                    .tipo("REANIMACION")
                    .nombreTipo("Box de Reanimación (Shock Room)")
                    .ocupado(false)
                    .build());
        }

        // 3. Boxes de Urgencia Adulto - 4 Unidades
        for (int i = 1; i <= 4; i++) {
            String boxId = String.format("BOX-ADULTO-%02d", i);
            estadoBoxes.put(boxId, BoxEstadoDTO.builder()
                    .boxId(boxId)
                    .tipo("URGENCIA_ADULTO")
                    .nombreTipo("Box Urgencia Adulto")
                    .ocupado(false)
                    .build());
        }

        // 4. Boxes de Urgencia Infantil - 3 Unidades
        for (int i = 1; i <= 3; i++) {
            String boxId = String.format("BOX-INFANTIL-%02d", i);
            estadoBoxes.put(boxId, BoxEstadoDTO.builder()
                    .boxId(boxId)
                    .tipo("URGENCIA_INFANTIL")
                    .nombreTipo("Box Urgencia Infantil")
                    .ocupado(false)
                    .build());
        }

        // 5. Boxes de Procedimientos / Curaciones - 3 Unidades
        for (int i = 1; i <= 3; i++) {
            String boxId = String.format("BOX-PROC-%02d", i);
            estadoBoxes.put(boxId, BoxEstadoDTO.builder()
                    .boxId(boxId)
                    .tipo("PROCEDIMIENTOS")
                    .nombreTipo("Box de Procedimientos / Curaciones")
                    .ocupado(false)
                    .build());
        }

        // 6. Boxes de Consulta Rápida - 3 Unidades
        for (int i = 1; i <= 3; i++) {
            String boxId = String.format("BOX-RAPIDA-%02d", i);
            estadoBoxes.put(boxId, BoxEstadoDTO.builder()
                    .boxId(boxId)
                    .tipo("CONSULTA_RAPIDA")
                    .nombreTipo("Box Consulta Rápida")
                    .ocupado(false)
                    .build());
        }

        // 7. Boxes Generales - 3 Unidades
        for (int i = 1; i <= 3; i++) {
            String boxId = String.format("BOX-GEN-%02d", i);
            estadoBoxes.put(boxId, BoxEstadoDTO.builder()
                    .boxId(boxId)
                    .tipo("GENERAL")
                    .nombreTipo("Box General")
                    .ocupado(false)
                    .build());
        }
    }

    private void inicializarTiemposBase() {
        tiemposEsperaPorCategoria.put("C1", new CopyOnWriteArrayList<>(List.of(0.5)));
        tiemposEsperaPorCategoria.put("C2", new CopyOnWriteArrayList<>(List.of(10.0)));
        tiemposEsperaPorCategoria.put("C3", new CopyOnWriteArrayList<>(List.of(35.0)));
        tiemposEsperaPorCategoria.put("C4", new CopyOnWriteArrayList<>(List.of(90.0)));
    }

    /**
     * Extrae el boxId explícito desde las observaciones si fue asignado (ej: [BOX_ID:BOX-ADULTO-01]).
     */
    public String extraerBoxIdExplicit(String obs) {
        if (obs == null || !obs.contains("[BOX_ID:")) return null;
        int start = obs.indexOf("[BOX_ID:") + "[BOX_ID:".length();
        int end = obs.indexOf("]", start);
        if (end > start) {
            return obs.substring(start, end).trim();
        }
        return null;
    }

    /**
     * Mapea el tipo de box requerido según las observaciones de enfermería o categoría Manchester.
     */
    public String extraerTipoBoxDesdeObservaciones(String obs, String cat) {
        if (obs != null) {
            if (obs.contains("[BOX_PENDIENTE:")) {
                int start = obs.indexOf("[BOX_PENDIENTE:") + "[BOX_PENDIENTE:".length();
                int end = obs.indexOf("]", start);
                if (end > start) {
                    return obs.substring(start, end).trim();
                }
            }
            String upper = obs.toUpperCase();
            if (upper.contains("REANIMACIÓN") || upper.contains("REANIMACION") || upper.contains("SHOCK ROOM")) {
                return "REANIMACION";
            }
            if (upper.contains("URGENCIA ADULTO")) {
                return "URGENCIA_ADULTO";
            }
            if (upper.contains("URGENCIA INFANTIL")) {
                return "URGENCIA_INFANTIL";
            }
            if (upper.contains("PROCEDIMIENTOS") || upper.contains("CURACIONES")) {
                return "PROCEDIMIENTOS";
            }
            if (upper.contains("CONSULTA RÁPIDA") || upper.contains("CONSULTA RAPIDA")) {
                return "CONSULTA_RAPIDA";
            }
            if (upper.contains("BOX GENERAL")) {
                return "GENERAL";
            }
        }
        if ("C1".equalsIgnoreCase(cat)) return "REANIMACION";
        if ("C2".equalsIgnoreCase(cat) || "C3".equalsIgnoreCase(cat)) return "URGENCIA_ADULTO";
        if ("C4".equalsIgnoreCase(cat) || "C5".equalsIgnoreCase(cat)) return "CONSULTA_RAPIDA";
        return "GENERAL";
    }

    /**
     * Busca un box HABILITADO (no ocupado) para el tipo de box requerido o el boxId preferido.
     * Retorna null si todos los boxes de ese tipo están ocupados actualmente.
     */
    public synchronized String buscarBoxHabilitadoParaAsignacion(String boxIdPreferido, String tipoRequerido) {
        sincronizarConTriageReal();

        if (boxIdPreferido != null && !boxIdPreferido.isBlank() && estadoBoxes.containsKey(boxIdPreferido.trim())) {
            BoxEstadoDTO pref = estadoBoxes.get(boxIdPreferido.trim());
            if (!pref.isOcupado() && !"TRIAGE_ENFERMERIA".equals(pref.getTipo())) {
                // REANIMACION (Shock Room) siempre está disponible para soporte vital crítico.
                // Los demás cubículos clínicos requieren obligatoriamente tener un médico de guardia activo asignado.
                if ("REANIMACION".equalsIgnoreCase(pref.getTipo()) || (pref.isTieneMedicoAsignado() && medicosEnBox.containsKey(pref.getBoxId()))) {
                    return pref.getBoxId();
                }
            }
        }

        if (tipoRequerido != null && !tipoRequerido.isBlank()) {
            for (BoxEstadoDTO b : estadoBoxes.values()) {
                if (!b.isOcupado() && tipoRequerido.equalsIgnoreCase(b.getTipo())) {
                    if ("REANIMACION".equalsIgnoreCase(b.getTipo()) || (b.isTieneMedicoAsignado() && medicosEnBox.containsKey(b.getBoxId()))) {
                        return b.getBoxId();
                    }
                }
            }
        }
        return null;
    }

    /**
     * Ocupa un Box de Evaluación de Enfermería (BOX-TRIAGE-01 o BOX-TRIAGE-02) cuando la enfermera
     * abre el modal de categorización para evaluar a un paciente de la Sala de Espera.
     */
    public synchronized String ocuparBoxTriageEnfermeria(String rut, String nombre, String enfermera) {
        String key = (rut != null && !rut.isBlank()) ? rut.trim().toUpperCase() : (nombre != null ? nombre.trim().toUpperCase() : "PACIENTE");

        // Verificar si ya tenía un box de triage asignado
        for (Map.Entry<String, BoxEstadoDTO> entry : evaluacionesTriageActivas.entrySet()) {
            BoxEstadoDTO existente = entry.getValue();
            if ((rut != null && rut.equalsIgnoreCase(existente.getRutPaciente()))
                    || (nombre != null && nombre.equalsIgnoreCase(existente.getNombrePaciente()))) {
                sincronizarConTriageReal();
                difundirMetricasConsolidadas();
                return existente.getBoxId();
            }
        }

        String boxElegido = "BOX-TRIAGE-01";
        if (evaluacionesTriageActivas.containsKey("BOX-TRIAGE-01") && !evaluacionesTriageActivas.containsKey("BOX-TRIAGE-02")) {
            boxElegido = "BOX-TRIAGE-02";
        }

        String nombreEnfermeraReal = resolverNombreEnfermeraReal(enfermera);

        BoxEstadoDTO dto = BoxEstadoDTO.builder()
                .boxId(boxElegido)
                .tipo("TRIAGE_ENFERMERIA")
                .nombreTipo("Box Evaluación Enfermería")
                .ocupado(true)
                .nombrePaciente(nombre != null ? nombre : "Paciente en Triage")
                .rutPaciente(rut != null ? rut : key)
                .categoriaTriage("TRIAGE")
                .medicoAsignado(nombreEnfermeraReal)
                .horaOcupacion(LocalDateTime.now())
                .build();

        evaluacionesTriageActivas.put(boxElegido, dto);
        sincronizarConTriageReal();
        difundirMetricasConsolidadas();
        return boxElegido;
    }

    /**
     * Libera el Box de Evaluación de Enfermería cuando la enfermera finaliza o cancela la evaluación.
     */
    public synchronized void liberarBoxTriageEnfermeria(String rut, String nombre) {
        evaluacionesTriageActivas.entrySet().removeIf(entry -> {
            BoxEstadoDTO b = entry.getValue();
            boolean matchRut = rut != null && !rut.isBlank() && b.getRutPaciente() != null && rut.trim().equalsIgnoreCase(b.getRutPaciente().trim());
            boolean matchNombre = nombre != null && !nombre.isBlank() && b.getNombrePaciente() != null && nombre.trim().equalsIgnoreCase(b.getNombrePaciente().trim());
            return matchRut || matchNombre;
        });
        sincronizarConTriageReal();
        difundirMetricasConsolidadas();
    }

    /**
     * Resuelve el nombre real de una enfermera o profesional registrado para BOX-TRIAGE.
     */
    public String resolverNombreEnfermeraReal(String candidato) {
        if (candidato != null && !candidato.isBlank()
                && !candidato.toLowerCase().contains("turno")
                && !candidato.equalsIgnoreCase("Enfermería Triage")) {
            return candidato.trim();
        }
        try {
            List<Usuario> todos = usuarioRepository.findAll();
            for (Usuario u : todos) {
                if (!Boolean.TRUE.equals(u.getEstado()) || u.getRoles() == null) continue;
                boolean esEnf = u.getRoles().stream()
                        .anyMatch(r -> r.getNombreRol() != null && r.getNombreRol().toUpperCase().contains("ENFERM"));
                if (esEnf && u.getNombre() != null && !u.getNombre().isBlank()) {
                    return u.getNombre().trim();
                }
            }
            for (Usuario u : todos) {
                if (!Boolean.TRUE.equals(u.getEstado()) || u.getRoles() == null) continue;
                boolean esMed = u.getRoles().stream()
                        .anyMatch(r -> r.getNombreRol() != null && r.getNombreRol().toUpperCase().contains("MEDIC"));
                if (esMed && u.getNombre() != null && !u.getNombre().isBlank()) {
                    return u.getNombre().trim();
                }
            }
        } catch (Exception ignored) {
        }
        return "Enf. Clínica RedNorte";
    }

    /**
     * Resuelve el nombre real del médico/a o enfermero/a para mostrar en la tarjeta del Box en el Monitor en Vivo,
     * SIN sobrescribir medicoTratante en la base de datos cuando el paciente está "Sin preferencia de médico"
     * (para que siga apareciendo en el dashboard de todos los médicos).
     */
    public String resolverNombreProfesionalReal(ListaEspera l, String obs) {
        String actual = l != null ? l.getMedicoTratante() : null;
        if (actual != null && !actual.isBlank()
                && !actual.toLowerCase().contains("turno")
                && !actual.toLowerCase().contains("sin asignar")
                && !actual.toLowerCase().contains("sin preferencia")) {
            return actual.trim();
        }

        if (obs != null && obs.contains("[ENFERMERA:")) {
            int s = obs.indexOf("[ENFERMERA:") + "[ENFERMERA:".length();
            int e = obs.indexOf("]", s);
            if (e > s) {
                String enf = obs.substring(s, e).trim();
                if (!enf.isBlank()) {
                    return enf.toLowerCase().startsWith("enf") ? enf : "Enf. " + enf;
                }
            }
        }

        String enfReal = resolverNombreEnfermeraReal(null);
        return enfReal.toLowerCase().startsWith("enf") ? enfReal : "Enf. " + enfReal;
    }

    /**
     * Limpia asignaciones automáticas previas de "Dr. Juan Pérez" en pacientes activos que fueron ingresados sin preferencia,
     * para que vuelvan a estar visibles en el dashboard de todos los médicos.
     */
    private void limpiarAsignacionesAutomaticasDrJuanPerez() {
        try {
            List<ListaEspera> activos = listaEsperaRepository.findActivosOrdenadosPorPrioridad();
            for (ListaEspera l : activos) {
                if (l.getMedicoTratante() != null && l.getMedicoTratante().contains("Juan Pérez")) {
                    String obs = l.getObservaciones() != null ? l.getObservaciones() : "";
                    if (!obs.contains("Traspaso de caso")) {
                        l.setMedicoTratante(null);
                        listaEsperaRepository.save(l);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Verifica que el evento pertenezca exclusivamente a un usuario registrado en la base de datos.
     */
    private boolean esUsuarioRegistrado(String rut, String nombre) {
        try {
            if (rut != null && !rut.isBlank() && !"N/A".equalsIgnoreCase(rut)) {
                Optional<Usuario> porRut = usuarioRepository.findByRut(rut.trim());
                if (porRut.isPresent()) {
                    return true;
                }
            }
            if (nombre != null && !nombre.isBlank()) {
                String buscado = nombre.trim();
                return usuarioRepository.findAll().stream()
                        .anyMatch(u -> u.getNombre() != null && u.getNombre().trim().equalsIgnoreCase(buscado));
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /**
     * Sincroniza el estado de ocupación de los 20 boxes (incluyendo BOX-TRIAGE, BOX-REAN y especialidades)
     * y los contadores de espera exclusivamente con los pacientes reales activos en ListaEspera.
     * Si un paciente ya fue dado de alta (ATENDIDO) o no está EN_ATENCION, su box se libera de inmediato.
     */
    public synchronized void sincronizarConTriageReal() {
        try {
            List<ListaEspera> activos = listaEsperaRepository.findActivosOrdenadosPorPrioridad();

            // Limpiar todos los boxes antes de proyectar el estado real
            for (BoxEstadoDTO b : estadoBoxes.values()) {
                limpiarBox(b);
            }

            // 1. Proyectar pacientes que están actualmente siendo evaluados en BOX-TRIAGE-01 / BOX-TRIAGE-02
            Set<String> rutsPendientes = new HashSet<>();
            for (ListaEspera l : activos) {
                if ("PENDIENTE".equalsIgnoreCase(l.getEstado()) && l.getPaciente() != null && l.getPaciente().getUsuario() != null && l.getPaciente().getUsuario().getRut() != null) {
                    rutsPendientes.add(l.getPaciente().getUsuario().getRut().trim().toUpperCase());
                }
            }
            evaluacionesTriageActivas.entrySet().removeIf(e -> {
                String r = e.getValue().getRutPaciente();
                return r != null && !rutsPendientes.contains(r.trim().toUpperCase());
            });
            for (Map.Entry<String, BoxEstadoDTO> entry : evaluacionesTriageActivas.entrySet()) {
                BoxEstadoDTO targetBox = estadoBoxes.get(entry.getKey());
                BoxEstadoDTO source = entry.getValue();
                if (targetBox != null) {
                    targetBox.setOcupado(true);
                    targetBox.setNombrePaciente(source.getNombrePaciente());
                    targetBox.setRutPaciente(source.getRutPaciente());
                    targetBox.setCategoriaTriage("TRIAGE");
                    targetBox.setMedicoAsignado(source.getMedicoAsignado());
                    targetBox.setHoraOcupacion(source.getHoraOcupacion());
                }
            }

            int c1 = 0, c2 = 0, c3 = 0, c4 = 0;

            for (ListaEspera l : activos) {
                Usuario u = l.getPaciente() != null ? l.getPaciente().getUsuario() : null;
                String nombre = u != null && u.getNombre() != null ? u.getNombre() : "Paciente";
                String rut = u != null && u.getRut() != null ? u.getRut() : "N/A";
                String obs = l.getObservaciones() != null ? l.getObservaciones() : "";

                String cat;
                if (obs.contains("C1")) cat = "C1";
                else if ("ALTA".equalsIgnoreCase(l.getNivelUrgencia()) || obs.contains("C2")) cat = "C2";
                else if ("BAJA".equalsIgnoreCase(l.getNivelUrgencia()) || obs.contains("C4") || obs.contains("C5")) cat = "C4";
                else cat = "C3";

                if ("EN_ATENCION".equalsIgnoreCase(l.getEstado())) {
                    String boxExplicit = extraerBoxIdExplicit(obs);
                    String tipoRequerido = extraerTipoBoxDesdeObservaciones(obs, cat);
                    String profesionalReal = resolverNombreProfesionalReal(l, obs);
                    asignarBoxEnMemoria(
                            boxExplicit,
                            tipoRequerido,
                            nombre,
                            rut,
                            cat,
                            profesionalReal,
                            l.getFechaAtencion() != null ? l.getFechaAtencion() : LocalDateTime.now()
                    );
                } else {
                    // Si está en BOX-TRIAGE evaluándose con la enfermera, no duplicarlo como libre en sala, pero mantener métrica
                    if ("C1".equals(cat)) c1++;
                    else if ("C2".equals(cat)) c2++;
                    else if ("C4".equals(cat)) c4++;
                    else c3++;
                }
            }

            this.esperaC1 = c1;
            this.esperaC2 = c2;
            this.esperaC3 = c3;
            this.esperaC4 = c4;
        } catch (Exception e) {
            log.debug("Sincronización con Triage omitida: {}", e.getMessage());
        }
    }

    public synchronized void procesarEventoEnMemoria(EventoHospitalarioDTO evento) {
        if (evento == null || evento.getEventId() == null) return;
        if (!eventosProcesadosIds.add(evento.getEventId())) {
            return; // Idempotencia garantizada
        }

        // Ignorar cualquier evento antiguo o simulado que no corresponda a un usuario registrado real
        if (!esUsuarioRegistrado(evento.getRut(), evento.getNombrePaciente())) {
            log.debug("Evento ignorado por pertenecer a usuario no registrado: {} ({})", evento.getNombrePaciente(), evento.getRut());
            return;
        }

        if (evento.getTimestamp() == null) {
            evento.setTimestamp(LocalDateTime.now());
        }

        totalEventosProcesados.incrementAndGet();
        ventanaEventos.add(evento);
        ultimosEventosLog.add(0, evento);
        if (ultimosEventosLog.size() > 15) {
            ultimosEventosLog.remove(ultimosEventosLog.size() - 1);
        }

        // Purgar eventos fuera de la ventana deslizante de 60 minutos
        LocalDateTime corte60m = LocalDateTime.now().minusMinutes(60);
        ventanaEventos.removeIf(e -> e.getTimestamp() != null && e.getTimestamp().isBefore(corte60m));

        String cat = evento.getCategoriaTriage() != null ? evento.getCategoriaTriage().toUpperCase() : "C3";

        switch (evento.getTipoEvento()) {
            case PACIENTE_ARRIBO -> {
                if (evento.getTiempoEsperaMinutos() != null && evento.getTiempoEsperaMinutos() > 0) {
                    registrarTiempoEspera(cat, evento.getTiempoEsperaMinutos());
                }
            }
            case TRIAGE_COMPLETADO -> {
                if (evento.getTiempoEsperaMinutos() != null && evento.getTiempoEsperaMinutos() > 0) {
                    registrarTiempoEspera(cat, evento.getTiempoEsperaMinutos());
                }
            }
            case ESCALAMIENTO_CRITICO_LIS -> {
                alertasPanicoActivas++;
                registrarTiempoEspera("C1", 0.4);
            }
            case BOX_ASIGNADO -> {
                if (evento.getTiempoEsperaMinutos() != null && evento.getTiempoEsperaMinutos() > 0) {
                    registrarTiempoEspera(cat, evento.getTiempoEsperaMinutos());
                }
            }
            case PACIENTE_ALTA -> {
                liberarBoxEnMemoria(evento.getBoxId(), evento.getNombrePaciente(), evento.getRut());
            }
        }

        // Reconciliar los 20 boxes y contadores con el estado real de ListaEspera para que jamás quede un paciente atrapado
        sincronizarConTriageReal();
    }

    private void asignarBoxEnMemoria(String boxIdPreferido, String tipoRequerido, String nombrePaciente, String rut, String categoria, String medico, LocalDateTime horaOcupacion) {
        // Si el paciente ya estaba en algún otro box, liberarlo primero para evitar duplicados
        liberarBoxPorPaciente(nombrePaciente, rut);

        BoxEstadoDTO box = null;
        String tipoObjetivo = (tipoRequerido != null && !tipoRequerido.isBlank())
                ? tipoRequerido
                : ("C1".equalsIgnoreCase(categoria) ? "REANIMACION" : "GENERAL");

        // 1. Si tiene un box específico asignado y está libre
        if (boxIdPreferido != null && estadoBoxes.containsKey(boxIdPreferido)) {
            BoxEstadoDTO preferido = estadoBoxes.get(boxIdPreferido);
            if (!preferido.isOcupado() && !"TRIAGE_ENFERMERIA".equals(preferido.getTipo())) {
                box = preferido;
            }
        }

        // 2. Buscar primer box libre del tipo requerido (ej. REANIMACION, URGENCIA_ADULTO, PROCEDIMIENTOS, etc.)
        if (box == null) {
            for (BoxEstadoDTO candidato : estadoBoxes.values()) {
                if (!candidato.isOcupado() && tipoObjetivo.equalsIgnoreCase(candidato.getTipo())) {
                    box = candidato;
                    break;
                }
            }
        }

        // 3. Fallback si ya estaba EN_ATENCION y todos los de su subtipo estaban llenos: buscar en GENERAL o cualquier box clínico libre (excepto TRIAGE_ENFERMERIA)
        if (box == null) {
            for (BoxEstadoDTO candidato : estadoBoxes.values()) {
                if (!candidato.isOcupado() && !"TRIAGE_ENFERMERIA".equals(candidato.getTipo())) {
                    box = candidato;
                    break;
                }
            }
        }

        if (box != null) {
            box.setOcupado(true);
            box.setNombrePaciente(nombrePaciente != null ? nombrePaciente : "Paciente Urgencia");
            box.setRutPaciente(rut != null ? rut : "En atención");
            box.setCategoriaTriage(categoria != null ? categoria : "C3");

            String profesional = medico;
            MedicoTurnoBoxDTO m = medicosEnBox.get(box.getBoxId());
            if (m != null) {
                box.setTieneMedicoAsignado(true);
                box.setMedicoDeTurno(m.getNombreMedico());
                box.setRutMedicoDeTurno(m.getRutMedico());
                box.setEspecialidadMedico(m.getEspecialidad());
                if (profesional == null || profesional.isBlank() || profesional.toLowerCase().contains("turno") || profesional.toLowerCase().contains("sin asignar")) {
                    profesional = m.getNombreMedico();
                }
            }
            box.setMedicoAsignado(profesional != null ? profesional : "Médico de Turno");
            box.setHoraOcupacion(horaOcupacion != null ? horaOcupacion : LocalDateTime.now());
        }
    }

    private boolean liberarBoxPorPaciente(String nombrePaciente, String rut) {
        boolean liberado = false;
        for (BoxEstadoDTO b : estadoBoxes.values()) {
            if (!b.isOcupado()) continue;
            boolean matchRut = rut != null && !rut.isBlank() && b.getRutPaciente() != null
                    && rut.trim().equalsIgnoreCase(b.getRutPaciente().trim());
            boolean matchNombre = nombrePaciente != null && !nombrePaciente.isBlank() && b.getNombrePaciente() != null
                    && nombrePaciente.trim().equalsIgnoreCase(b.getNombrePaciente().trim());
            if (matchRut || matchNombre) {
                limpiarBox(b);
                liberado = true;
            }
        }
        return liberado;
    }

    public synchronized void liberarBoxEnMemoria(String boxId, String nombrePaciente, String rut) {
        if (boxId != null) {
            evaluacionesTriageActivas.remove(boxId);
        }
        liberarBoxTriageEnfermeria(rut, nombrePaciente);

        // 1. Buscar primero por RUT o Nombre en TODOS los 20 boxes (incluyendo BOX-REAN-01 y BOX-REAN-02)
        if (liberarBoxPorPaciente(nombrePaciente, rut)) {
            return;
        }
        // 2. Si viene boxId explícito, liberar ese box (sea REANIMACION o GENERAL)
        if (boxId != null && estadoBoxes.containsKey(boxId)) {
            BoxEstadoDTO b = estadoBoxes.get(boxId);
            if (b.isOcupado()) {
                limpiarBox(b);
                return;
            }
        }
        // 3. Fallback: liberar cualquier box ocupado (incluyendo REANIMACION)
        for (BoxEstadoDTO b : estadoBoxes.values()) {
            if (b.isOcupado()) {
                limpiarBox(b);
                return;
            }
        }
    }

    private void limpiarBox(BoxEstadoDTO b) {
        b.setOcupado(false);
        b.setNombrePaciente(null);
        b.setRutPaciente(null);
        b.setCategoriaTriage(null);
        b.setMedicoAsignado(null);
        b.setHoraOcupacion(null);

        MedicoTurnoBoxDTO m = medicosEnBox.get(b.getBoxId());
        if (m != null) {
            b.setTieneMedicoAsignado(true);
            b.setMedicoDeTurno(m.getNombreMedico());
            b.setRutMedicoDeTurno(m.getRutMedico());
            b.setEspecialidadMedico(m.getEspecialidad());
        } else {
            b.setTieneMedicoAsignado(false);
            b.setMedicoDeTurno(null);
            b.setRutMedicoDeTurno(null);
            b.setEspecialidadMedico(null);
        }
    }

    public synchronized Map<String, MedicoTurnoBoxDTO> obtenerMedicosEnTurno() {
        return new LinkedHashMap<>(medicosEnBox);
    }

    public synchronized MetricasSaturacionDTO adscribirMedicoABox(String boxId, String nombreMedico, String rutMedico, String especialidad) {
        if (boxId == null || boxId.isBlank()) {
            return calcularSnapshotEnMemoria();
        }
        String cleanBox = boxId.trim();
        String cleanRut = rutMedico != null ? rutMedico.trim() : null;
        String cleanNombre = nombreMedico != null ? nombreMedico.trim() : "Médico de Turno";

        // Regla de Exclusión Mutua: Si el box ya está asignado a OTRO médico activo, rechazar con conflicto
        MedicoTurnoBoxDTO ocupanteActual = medicosEnBox.get(cleanBox);
        if (ocupanteActual != null) {
            boolean esElMismoRut = cleanRut != null && !cleanRut.isBlank() && cleanRut.equalsIgnoreCase(ocupanteActual.getRutMedico());
            boolean esElMismoNombre = cleanNombre.equalsIgnoreCase(ocupanteActual.getNombreMedico());
            if (!esElMismoRut && !esElMismoNombre) {
                throw new IllegalArgumentException("El box " + cleanBox + " ya está asignado al facultativo " 
                        + ocupanteActual.getNombreMedico() + ". Por favor seleccione un box disponible.");
            }
        }

        // Si el médico ya tenía otro box asignado, desvincularlo primero para garantizar 1 box activo por médico
        medicosEnBox.entrySet().removeIf(entry -> {
            MedicoTurnoBoxDTO dto = entry.getValue();
            boolean matchRut = cleanRut != null && !cleanRut.isBlank() && cleanRut.equalsIgnoreCase(dto.getRutMedico());
            boolean matchNombre = cleanNombre.equalsIgnoreCase(dto.getNombreMedico());
            return matchRut || matchNombre;
        });

        // Registrar adscripción de turno
        MedicoTurnoBoxDTO nuevo = MedicoTurnoBoxDTO.builder()
                .boxId(cleanBox)
                .nombreMedico(cleanNombre)
                .rutMedico(cleanRut)
                .especialidad(especialidad != null && !especialidad.isBlank() ? especialidad.trim() : "Medicina General")
                .fechaAsignacion(LocalDateTime.now())
                .build();
        medicosEnBox.put(cleanBox, nuevo);

        sincronizarConTriageReal();
        difundirMetricasConsolidadas();
        return calcularSnapshotEnMemoria();
    }

    public synchronized MetricasSaturacionDTO desvincularMedicoDeBox(String boxId, String rutMedico) {
        return desvincularMedicoDeBox(boxId, rutMedico, null);
    }

    public synchronized MetricasSaturacionDTO desvincularMedicoDeBox(String boxId, String rutMedico, String nombreMedico) {
        if (boxId != null && !boxId.isBlank()) {
            medicosEnBox.remove(boxId.trim());
        }
        String cleanRut = (rutMedico != null && !rutMedico.isBlank()) ? rutMedico.trim() : null;
        String cleanNombre = (nombreMedico != null && !nombreMedico.isBlank() && !nombreMedico.toLowerCase().contains("guardia")) ? nombreMedico.trim() : null;
        if (cleanRut != null || cleanNombre != null) {
            medicosEnBox.entrySet().removeIf(e -> {
                MedicoTurnoBoxDTO dto = e.getValue();
                boolean matchRut = cleanRut != null && cleanRut.equalsIgnoreCase(dto.getRutMedico());
                boolean matchNombre = cleanNombre != null && (cleanNombre.equalsIgnoreCase(dto.getNombreMedico())
                        || cleanNombre.toLowerCase().contains(dto.getNombreMedico().toLowerCase())
                        || dto.getNombreMedico().toLowerCase().contains(cleanNombre.toLowerCase()));
                return matchRut || matchNombre;
            });
        }
        sincronizarConTriageReal();
        difundirMetricasConsolidadas();
        return calcularSnapshotEnMemoria();
    }

    @lombok.Data
    @lombok.Builder
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class MedicoTurnoBoxDTO {
        private String boxId;
        private String nombreMedico;
        private String rutMedico;
        private String especialidad;
        private LocalDateTime fechaAsignacion;
    }

    private void registrarTiempoEspera(String categoria, Double minutos) {
        String key = categoria.startsWith("C1") ? "C1"
                : (categoria.startsWith("C2") ? "C2"
                : (categoria.startsWith("C4") ? "C4" : "C3"));
        List<Double> lista = tiemposEsperaPorCategoria.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
        lista.add(minutos);
        if (lista.size() > 25) {
            lista.remove(0);
        }
    }

    public synchronized MetricasSaturacionDTO calcularSnapshotEnMemoria() {
        sincronizarConTriageReal();

        int totales = estadoBoxes.size();
        int ocupados = 0;
        int reanTotales = 0;
        int reanOcupados = 0;

        List<BoxEstadoDTO> detalleBoxes = new ArrayList<>();
        for (BoxEstadoDTO b : estadoBoxes.values()) {
            if (b.isOcupado()) ocupados++;
            if ("REANIMACION".equals(b.getTipo())) {
                reanTotales++;
                if (b.isOcupado()) reanOcupados++;
            }
            detalleBoxes.add(b);
        }

        double porcentajeOcupacion = totales > 0 ? Math.round(((ocupados * 100.0) / totales) * 10.0) / 10.0 : 0.0;

        LocalDateTime ahora = LocalDateTime.now();
        LocalDateTime hace30m = ahora.minusMinutes(30);
        int arribos30m = (int) ventanaEventos.stream()
                .filter(e -> e.getTipoEvento() == TipoEventoHospitalario.PACIENTE_ARRIBO
                        && e.getTimestamp() != null && e.getTimestamp().isAfter(hace30m))
                .count();

        int arribos60m = ventanaEventos.size();

        Map<String, Integer> desglose = new LinkedHashMap<>();
        desglose.put("C1_RESUCITACION", esperaC1);
        desglose.put("C2_EMERGENCIA", esperaC2);
        desglose.put("C3_URGENCIA", esperaC3);
        desglose.put("C4_MENOR", esperaC4);

        int totalEspera = esperaC1 + esperaC2 + esperaC3 + esperaC4;

        Map<String, Double> promedios = new LinkedHashMap<>();
        promedios.put("C1", calcularPromedio("C1", 0.5));
        promedios.put("C2", calcularPromedio("C2", 10.0));
        promedios.put("C3", calcularPromedio("C3", 35.0 + (esperaC3 * 1.5)));
        promedios.put("C4", calcularPromedio("C4", 90.0 + (esperaC4 * 2.0)));

        String indiceSaturacion;
        String mensajeAlerta;
        if (porcentajeOcupacion >= 85.0 || reanOcupados >= reanTotales || esperaC1 > 0) {
            indiceSaturacion = "CRITICO_ROJO";
            mensajeAlerta = reanOcupados >= reanTotales
                    ? "🚨 SATURACIÓN CRÍTICA: Shock Room al 100% y pacientes de alta complejidad en curso. Activar protocolo de derivación."
                    : "🚨 ALERTA ROJA OPERATIVA: Paciente C1 en espera/atención inmediata o saturación sobre 85% (" + porcentajeOcupacion + "%).";
        } else if (porcentajeOcupacion >= 70.0 || totalEspera >= 10) {
            indiceSaturacion = "ALERTA_AMARILLO";
            mensajeAlerta = "⚠️ ALERTA PREVENTIVA: Ocupación de boxes en " + porcentajeOcupacion + "% con " + totalEspera + " pacientes en sala de espera.";
        } else {
            indiceSaturacion = "NORMAL_VERDE";
            mensajeAlerta = "✅ OPERACIÓN FLUIDA: Capacidad hospitalaria dentro de SLA MINSAL (" + porcentajeOcupacion + "% de ocupación, " + ocupados + "/20 boxes en uso).";
        }

        return MetricasSaturacionDTO.builder()
                .timestamp(ahora)
                .pacientesEnEsperaTotal(totalEspera)
                .pacientesEnAtencionTotal(ocupados)
                .desgloseEspera(desglose)
                .tiemposPromedioEsperaMinutos(promedios)
                .capacidadBoxes(CapacidadBoxesDTO.builder()
                        .boxesTotales(totales)
                        .boxesOcupados(ocupados)
                        .boxesReanimacionTotales(reanTotales)
                        .boxesReanimacionOcupados(reanOcupados)
                        .porcentajeOcupacion(porcentajeOcupacion)
                        .detalleBoxes(detalleBoxes)
                        .build())
                .tasaLlegadaUltimos30Min(arribos30m)
                .tasaLlegadaUltimaHora(arribos60m)
                .alertasPanicoLisActivas(alertasPanicoActivas)
                .totalEventosProcesadosStream(totalEventosProcesados.get())
                .indiceSaturacion(indiceSaturacion)
                .mensajeAlertaOperativa(mensajeAlerta)
                .ultimosEventosStream(new ArrayList<>(ultimosEventosLog))
                .build();
    }

    private double calcularPromedio(String key, double valorPorDefecto) {
        List<Double> lista = tiemposEsperaPorCategoria.get(key);
        if (lista == null || lista.isEmpty()) return Math.round(valorPorDefecto * 10.0) / 10.0;
        double avg = lista.stream().mapToDouble(Double::doubleValue).average().orElse(valorPorDefecto);
        return Math.round(avg * 10.0) / 10.0;
    }

    /**
     * Emisión periódica cada 3 segundos hacia los clientes Angular suscritos a /topic/metricas-urgencia
     */
    @Scheduled(fixedRate = 3000)
    public void difundirMetricasConsolidadas() {
        try {
            MetricasSaturacionDTO snapshot = calcularSnapshotEnMemoria();
            wsTemplate.convertAndSend("/topic/metricas-urgencia", snapshot);
        } catch (Exception ignored) {
        }
    }
}
