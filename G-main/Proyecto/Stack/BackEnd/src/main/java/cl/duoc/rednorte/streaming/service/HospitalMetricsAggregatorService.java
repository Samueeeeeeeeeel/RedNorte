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
     * Inicializa los 20 boxes hospitalarios (2 Reanimación + 18 Generales) 100% libres,
     * sin ningún paciente ficticio o no registrado.
     */
    private synchronized void inicializarGrilla20Boxes() {
        estadoBoxes.clear();
        // 2 Boxes de Reanimación (Shock Room)
        estadoBoxes.put("BOX-REAN-01", BoxEstadoDTO.builder()
                .boxId("BOX-REAN-01").tipo("REANIMACION").ocupado(false).build());
        estadoBoxes.put("BOX-REAN-02", BoxEstadoDTO.builder()
                .boxId("BOX-REAN-02").tipo("REANIMACION").ocupado(false).build());

        // 18 Boxes Clínicos de Urgencia General
        for (int i = 1; i <= 18; i++) {
            String boxId = String.format("BOX-%02d", i);
            estadoBoxes.put(boxId, BoxEstadoDTO.builder()
                    .boxId(boxId)
                    .tipo("GENERAL")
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
     * Sincroniza el estado de ocupación de los 20 boxes (incluyendo BOX-REAN-01 y BOX-REAN-02)
     * y los contadores de espera exclusivamente con los pacientes reales activos en ListaEspera.
     * Si un paciente ya fue dado de alta (ATENDIDO) o no está EN_ATENCION, su box se libera de inmediato.
     */
    public synchronized void sincronizarConTriageReal() {
        try {
            List<ListaEspera> activos = listaEsperaRepository.findActivosOrdenadosPorPrioridad();

            // Limpiar todos los boxes antes de proyectar los pacientes realmente EN_ATENCION
            for (BoxEstadoDTO b : estadoBoxes.values()) {
                limpiarBox(b);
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
                else if ("BAJA".equalsIgnoreCase(l.getNivelUrgencia()) || obs.contains("C4")) cat = "C4";
                else cat = "C3";

                if ("EN_ATENCION".equalsIgnoreCase(l.getEstado())) {
                    String boxPreferido = "C1".equals(cat)
                            ? "BOX-REAN-01"
                            : String.format("BOX-%02d", (l.getIdListaEspera() % 18) + 1);
                    asignarBoxEnMemoria(
                            boxPreferido,
                            nombre,
                            rut,
                            cat,
                            l.getMedicoTratante() != null && !l.getMedicoTratante().isBlank() ? l.getMedicoTratante() : "Médico de Turno",
                            l.getFechaAtencion() != null ? l.getFechaAtencion() : LocalDateTime.now()
                    );
                } else {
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

    private void asignarBoxEnMemoria(String boxIdPreferido, String nombrePaciente, String rut, String categoria, String medico, LocalDateTime horaOcupacion) {
        // Si el paciente ya estaba en algún otro box, liberarlo primero para evitar duplicados
        liberarBoxPorPaciente(nombrePaciente, rut);

        BoxEstadoDTO box = null;
        boolean requiereRean = "C1".equalsIgnoreCase(categoria);

        if (boxIdPreferido != null && estadoBoxes.containsKey(boxIdPreferido)) {
            BoxEstadoDTO preferido = estadoBoxes.get(boxIdPreferido);
            if (!preferido.isOcupado() && (!requiereRean || "REANIMACION".equals(preferido.getTipo()))) {
                box = preferido;
            }
        }

        if (box == null) {
            // Buscar primer box disponible del tipo adecuado (REANIMACION para C1, GENERAL para C2-C4)
            for (BoxEstadoDTO candidato : estadoBoxes.values()) {
                if (!candidato.isOcupado() && (requiereRean ? "REANIMACION".equals(candidato.getTipo()) : "GENERAL".equals(candidato.getTipo()))) {
                    box = candidato;
                    break;
                }
            }
            // Si aún no hay del tipo específico, buscar cualquier box libre
            if (box == null) {
                for (BoxEstadoDTO candidato : estadoBoxes.values()) {
                    if (!candidato.isOcupado()) {
                        box = candidato;
                        break;
                    }
                }
            }
        }

        if (box != null) {
            box.setOcupado(true);
            box.setNombrePaciente(nombrePaciente != null ? nombrePaciente : "Paciente Urgencia");
            box.setRutPaciente(rut != null ? rut : "En atención");
            box.setCategoriaTriage(categoria != null ? categoria : "C3");
            box.setMedicoAsignado(medico != null ? medico : "Médico de Turno");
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
