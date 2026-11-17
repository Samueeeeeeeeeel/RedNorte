package cl.duoc.rednorte.streaming.service;

import cl.duoc.rednorte.config.RabbitStreamConfig;
import cl.duoc.rednorte.streaming.SlaAlertEvent;
import cl.duoc.rednorte.streaming.SlaAlertEventType;
import cl.duoc.rednorte.streaming.SlaCaseState;
import cl.duoc.rednorte.streaming.SlaCaseStatus;
import cl.duoc.rednorte.streaming.SlaEvaluationService;
import cl.duoc.rednorte.streaming.SlaProperties;
import cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO;
import cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rabbitmq.stream.Consumer;
import com.rabbitmq.stream.Environment;
import com.rabbitmq.stream.OffsetSpecification;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class SlaStreamConsumer {

    private static final Logger log = LoggerFactory.getLogger(SlaStreamConsumer.class);
    private static final int MAX_RECENT_ALERTS = 100;

    private final Environment streamEnv;
    private final SlaEvaluationService evaluationService;
    private final SlaProperties properties;
    private final ObjectMapper objectMapper;
    private final Map<String, SlaCaseState> activeCases = new ConcurrentHashMap<>();
    private final List<SlaAlertEvent> recentAlerts = new CopyOnWriteArrayList<>();

    private Consumer consumer;

    public SlaStreamConsumer(
            Environment streamEnv,
            SlaEvaluationService evaluationService,
            SlaProperties properties) {
        this.streamEnv = streamEnv;
        this.evaluationService = evaluationService;
        this.properties = properties;
        this.objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    @PostConstruct
    public void start() {
        if (!properties.isEnabled()) {
            log.info("[SLA STREAM] Consumidor desactivado. Habilitar con rednorte.streaming.sla.enabled=true");
            return;
        }

        try {
            consumer = streamEnv.consumerBuilder()
                    .name(properties.getConsumerName())
                    .stream(RabbitStreamConfig.STREAM_HOSPITAL_EVENTOS)
                    .offset(OffsetSpecification.first())
                    .messageHandler((context, message) -> {
                        try {
                            EventoHospitalarioDTO event = objectMapper.readValue(
                                    message.getBodyAsBinary(), EventoHospitalarioDTO.class);
                            processEvent(event, context.offset());
                            context.storeOffset();
                        } catch (Exception ex) {
                            log.warn("[SLA STREAM] Evento no procesado en offset {}: {}",
                                    context.offset(), ex.getMessage());
                        }
                    })
                    .build();
            log.info("[SLA STREAM] Consumidor {} iniciado sobre {}",
                    properties.getConsumerName(), RabbitStreamConfig.STREAM_HOSPITAL_EVENTOS);
        } catch (Exception ex) {
            log.warn("[SLA STREAM] No fue posible iniciar el consumidor: {}", ex.getMessage());
        }
    }

    public synchronized void processEvent(EventoHospitalarioDTO event, long offset) {
        if (event == null || event.getTipoEvento() == null) {
            return;
        }

        String attentionId = attentionId(event);
        Instant occurredAt = toInstant(event.getTimestamp());
        SlaCaseState previous = activeCases.get(attentionId);

        switch (event.getTipoEvento()) {
            case PACIENTE_ARRIBO, TRIAGE_COMPLETADO -> {
                String category = categoryOrDefault(event.getCategoriaTriage());
                Instant waitingSince = previous != null
                        ? previous.waitingSince()
                        : deriveWaitingSince(event, occurredAt);
                SlaCaseState current = evaluationService.evaluateWaiting(
                        attentionId,
                        patientId(event),
                        patientName(event),
                        category,
                        waitingSince,
                        occurredAt,
                        offset);
                activeCases.put(attentionId, current);
                publishTransition(previous, current, occurredAt, offset);
            }
            case ESCALAMIENTO_CRITICO_LIS -> {
                if (previous != null) {
                    SlaCaseState current = evaluationService.recategorize(
                            previous, "C1", occurredAt, offset);
                    activeCases.put(attentionId, current);
                    publishTransition(previous, current, occurredAt, offset);
                }
            }
            case BOX_ASIGNADO, PACIENTE_ALTA -> resolveCase(
                    attentionId, previous, occurredAt, offset);
        }
    }

    @Scheduled(fixedDelayString = "${rednorte.streaming.sla.scan-interval-ms:30000}")
    public void reevaluateWaitingCases() {
        if (!properties.isEnabled()) {
            return;
        }
        Instant now = Instant.now();
        for (Map.Entry<String, SlaCaseState> entry : activeCases.entrySet()) {
            SlaCaseState previous = entry.getValue();
            if (previous.status() == SlaCaseStatus.RESOLVED) {
                continue;
            }
            SlaCaseState current = evaluationService.evaluateWaiting(
                    previous.attentionId(),
                    previous.patientId(),
                    previous.patientName(),
                    previous.category(),
                    previous.waitingSince(),
                    now,
                    previous.lastProcessedOffset());
            activeCases.put(entry.getKey(), current);
            publishTransition(previous, current, now, previous.lastProcessedOffset());
        }
    }

    private void resolveCase(
            String attentionId,
            SlaCaseState previous,
            Instant occurredAt,
            long offset) {
        if (previous == null) {
            return;
        }
        SlaCaseState resolved = evaluationService.resolve(previous, occurredAt, offset);
        if (previous.status() == SlaCaseStatus.SLA_EXCEEDED) {
            addAlert(resolved, SlaAlertEventType.ALERTA_SLA_RESUELTA, occurredAt, offset);
        }
        activeCases.remove(attentionId);
    }

    private void publishTransition(
            SlaCaseState previous,
            SlaCaseState current,
            Instant occurredAt,
            long offset) {
        if (current.status() != SlaCaseStatus.SLA_EXCEEDED) {
            return;
        }
        if (previous == null || previous.status() != SlaCaseStatus.SLA_EXCEEDED) {
            addAlert(current, SlaAlertEventType.ALERTA_SLA_GENERADA, occurredAt, offset);
        } else if (!previous.category().equals(current.category())
                || !previous.threshold().equals(current.threshold())) {
            addAlert(current, SlaAlertEventType.ALERTA_SLA_ACTUALIZADA, occurredAt, offset);
        }
    }

    private void addAlert(
            SlaCaseState state,
            SlaAlertEventType type,
            Instant occurredAt,
            long offset) {
        SlaAlertEvent alert = new SlaAlertEvent(
                UUID.randomUUID(),
                state.attentionId(),
                state.patientId(),
                state.patientName(),
                state.category(),
                type,
                occurredAt,
                evaluationService.waitedFor(state, occurredAt),
                state.threshold(),
                offset);
        recentAlerts.add(0, alert);
        while (recentAlerts.size() > MAX_RECENT_ALERTS) {
            recentAlerts.remove(recentAlerts.size() - 1);
        }
        log.warn("[SLA STREAM] {} paciente={} categoria={} espera={} limite={} offset={}",
                type, state.patientName(), state.category(),
                alert.waitedFor(), alert.threshold(), offset);
    }

    private String attentionId(EventoHospitalarioDTO event) {
        if (event.getIdListaEspera() != null) {
            return "LISTA-" + event.getIdListaEspera();
        }
        if (event.getRut() != null && !event.getRut().isBlank()) {
            return "RUT-" + event.getRut().trim();
        }
        if (event.getPacienteId() != null) {
            return "PACIENTE-" + event.getPacienteId();
        }
        return "EVENTO-" + (event.getEventId() != null ? event.getEventId() : UUID.randomUUID());
    }

    private String patientId(EventoHospitalarioDTO event) {
        if (event.getPacienteId() != null) {
            return event.getPacienteId().toString();
        }
        return event.getRut() != null ? event.getRut() : "SIN-ID";
    }

    private String patientName(EventoHospitalarioDTO event) {
        return event.getNombrePaciente() != null && !event.getNombrePaciente().isBlank()
                ? event.getNombrePaciente()
                : "Paciente sin nombre";
    }

    private String categoryOrDefault(String category) {
        return category != null && !category.isBlank() ? category : "C3";
    }

    private Instant deriveWaitingSince(EventoHospitalarioDTO event, Instant occurredAt) {
        Double minutes = event.getTiempoEsperaMinutos();
        if (minutes == null || minutes <= 0) {
            return occurredAt;
        }
        return occurredAt.minusMillis(Math.round(minutes * 60_000d));
    }

    private Instant toInstant(LocalDateTime timestamp) {
        LocalDateTime value = timestamp != null ? timestamp : LocalDateTime.now();
        return value.atZone(ZoneId.systemDefault()).toInstant();
    }

    public Map<String, SlaCaseState> activeCasesSnapshot() {
        return Map.copyOf(activeCases);
    }

    public List<SlaAlertEvent> recentAlertsSnapshot() {
        return new ArrayList<>(recentAlerts);
    }

    @PreDestroy
    public void stop() {
        if (consumer != null) {
            consumer.close();
        }
    }
}