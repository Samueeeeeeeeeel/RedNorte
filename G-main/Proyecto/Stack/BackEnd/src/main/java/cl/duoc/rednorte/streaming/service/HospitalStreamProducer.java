package cl.duoc.rednorte.streaming.service;

import cl.duoc.rednorte.config.RabbitStreamConfig;
import cl.duoc.rednorte.streaming.dto.EscalamientoTriageEventDTO;
import cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO;
import cl.duoc.rednorte.streaming.dto.LaboratorioResultadoDTO;
import com.rabbitmq.stream.ByteCapacity;
import com.rabbitmq.stream.Environment;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.rabbit.stream.producer.RabbitStreamTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class HospitalStreamProducer {

    private static final Logger log = LoggerFactory.getLogger(HospitalStreamProducer.class);

    @Autowired
    private Environment streamEnv;

    @Autowired
    @Qualifier("labResultadosStreamTemplate")
    private RabbitStreamTemplate labStreamTemplate;

    @Autowired
    @Qualifier("triageEscalamientosStreamTemplate")
    private RabbitStreamTemplate escalamientosStreamTemplate;

    @Autowired
    @Qualifier("hospitalEventosStreamTemplate")
    private RabbitStreamTemplate hospitalEventosStreamTemplate;

    @Autowired
    @org.springframework.context.annotation.Lazy
    private HospitalMetricsAggregatorService metricsAggregator;

    @PostConstruct
    public void inicializarStreamsIdempotente() {
        crearStreamSiNoExiste(RabbitStreamConfig.STREAM_LAB_RESULTADOS, 500);
        crearStreamSiNoExiste(RabbitStreamConfig.STREAM_TRIAGE_ESCALAMIENTOS, 200);
        crearStreamSiNoExiste(RabbitStreamConfig.STREAM_HOSPITAL_EVENTOS, 500);
    }

    private void crearStreamSiNoExiste(String streamName, int maxSizeMb) {
        try {
            streamEnv.streamCreator()
                    .stream(streamName)
                    .maxLengthBytes(ByteCapacity.MB(maxSizeMb))
                    .maxAge(Duration.ofDays(7))
                    .create();
            log.info("✅ [RABBITMQ STREAM] Stream verificado/creado: {} ({} MB)", streamName, maxSizeMb);
        } catch (Exception e) {
            // Si ya existe con argumentos equivalentes o el broker está iniciando, se continúa sin bloquear
            log.debug("ℹ️ [RABBITMQ STREAM] Estado creación {}: {}", streamName, e.getMessage());
        }
    }

    /**
     * Publica un resultado clínico de Laboratorio (LIS) al stream inmutable rednorte.laboratorio.resultados
     */
    public void publicarResultadoLaboratorio(LaboratorioResultadoDTO dto) {
        if (dto.getEventId() == null || dto.getEventId().isBlank()) {
            dto.setEventId("evt-lab-" + UUID.randomUUID().toString().substring(0, 8));
        }
        if (dto.getTimestamp() == null) {
            dto.setTimestamp(LocalDateTime.now());
        }
        try {
            labStreamTemplate.convertAndSend(dto);
            log.info("📤 [STREAM LIS -> {}] Publicado resultado {} = {} {} (Paciente: {} | Panic={})",
                    RabbitStreamConfig.STREAM_LAB_RESULTADOS,
                    dto.getCodigoExamen(), dto.getValorMedido(), dto.getUnidadMedida(),
                    dto.getNombrePaciente(), dto.getEsValorPanico());
        } catch (Exception e) {
            log.error("⚠️ Error publicando en stream {}: {}", RabbitStreamConfig.STREAM_LAB_RESULTADOS, e.getMessage());
        }
    }

    /**
     * Publica una orden reactiva de escalamiento de Triage al stream rednorte.triage.escalamientos
     */
    public void publicarEscalamientoTriage(EscalamientoTriageEventDTO dto) {
        if (dto.getEscalamientoId() == null || dto.getEscalamientoId().isBlank()) {
            dto.setEscalamientoId("esc-" + UUID.randomUUID().toString().substring(0, 8));
        }
        if (dto.getTimestamp() == null) {
            dto.setTimestamp(LocalDateTime.now());
        }
        try {
            escalamientosStreamTemplate.convertAndSend(dto);
            log.warn("🚨 [STREAM ESCALAMIENTO -> {}] Paciente {} escalado de {} a {} ({})",
                    RabbitStreamConfig.STREAM_TRIAGE_ESCALAMIENTOS,
                    dto.getNombrePaciente(), dto.getPrioridadPrevia(), dto.getPrioridadNueva(), dto.getHallazgoCritico());
        } catch (Exception e) {
            log.error("⚠️ Error publicando en stream {}: {}", RabbitStreamConfig.STREAM_TRIAGE_ESCALAMIENTOS, e.getMessage());
        }
    }

    /**
     * Publica un evento operativo del ciclo de vida hospitalario al stream rednorte.eventos.hospitalarios (Propuesta 3)
     */
    public void publicarEventoHospitalario(EventoHospitalarioDTO dto) {
        if (dto.getEventId() == null || dto.getEventId().isBlank()) {
            dto.setEventId("evt-hosp-" + UUID.randomUUID().toString().substring(0, 8));
        }
        if (dto.getTimestamp() == null) {
            dto.setTimestamp(LocalDateTime.now());
        }
        try {
            hospitalEventosStreamTemplate.convertAndSend(dto);
            log.info("📊 [STREAM HOSPITAL -> {}] Evento {} registrado para paciente {} (Box: {}, Cat: {})",
                    RabbitStreamConfig.STREAM_HOSPITAL_EVENTOS,
                    dto.getTipoEvento(), dto.getNombrePaciente(), dto.getBoxId(), dto.getCategoriaTriage());
        } catch (Exception e) {
            log.error("⚠️ Error publicando en stream {}: {}", RabbitStreamConfig.STREAM_HOSPITAL_EVENTOS, e.getMessage());
        }
        if (metricsAggregator != null) {
            metricsAggregator.procesarEventoEnMemoria(dto);
            metricsAggregator.difundirMetricasConsolidadas();
        }
    }
}
