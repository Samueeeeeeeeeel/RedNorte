package cl.duoc.rednorte;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rabbitmq.stream.Environment;

import cl.duoc.rednorte.streaming.SlaAlertEventType;
import cl.duoc.rednorte.streaming.SlaCaseStatus;
import cl.duoc.rednorte.streaming.SlaEvaluationService;
import cl.duoc.rednorte.streaming.SlaProperties;
import cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO;
import cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario;
import cl.duoc.rednorte.streaming.service.SlaStreamConsumer;

class SlaStreamConsumerTest {

    private SlaStreamConsumer consumer;
    private LocalDateTime baseTime;

    @BeforeEach
    void setUp() {
        SlaProperties properties = new SlaProperties();
        consumer = new SlaStreamConsumer(
                mock(Environment.class),
                new SlaEvaluationService(properties),
                properties);
        baseTime = LocalDateTime.of(2026, 11, 17, 0, 0);
    }

    @Test
    void generatesAndResolvesAlertThroughHospitalFlow() {
        consumer.processEvent(event(
                TipoEventoHospitalario.PACIENTE_ARRIBO,
                "C3",
                91.0,
                baseTime), 100L);

        assertEquals(1, consumer.activeCasesSnapshot().size());
        assertEquals(
                SlaCaseStatus.SLA_EXCEEDED,
                consumer.activeCasesSnapshot().get("LISTA-99").status());
        assertEquals(
                SlaAlertEventType.ALERTA_SLA_GENERADA,
                consumer.recentAlertsSnapshot().get(0).type());

        consumer.processEvent(event(
                TipoEventoHospitalario.BOX_ASIGNADO,
                "C3",
                92.0,
                baseTime.plusMinutes(1)), 101L);

        assertTrue(consumer.activeCasesSnapshot().isEmpty());
        assertEquals(
                SlaAlertEventType.ALERTA_SLA_RESUELTA,
                consumer.recentAlertsSnapshot().get(0).type());
        assertEquals(2, consumer.recentAlertsSnapshot().size());
    }

    @Test
    void recategorizingFromC3ToC1RecalculatesSla() {
        consumer.processEvent(event(
                TipoEventoHospitalario.PACIENTE_ARRIBO,
                "C3",
                1.0,
                baseTime), 200L);

        assertEquals(
                SlaCaseStatus.WAITING_WITHIN_SLA,
                consumer.activeCasesSnapshot().get("LISTA-99").status());

        consumer.processEvent(event(
                TipoEventoHospitalario.TRIAGE_COMPLETADO,
                "C1",
                7.0,
                baseTime.plusMinutes(6)), 201L);

        assertEquals(
                SlaCaseStatus.SLA_EXCEEDED,
                consumer.activeCasesSnapshot().get("LISTA-99").status());
        assertEquals(
                SlaAlertEventType.ALERTA_SLA_GENERADA,
                consumer.recentAlertsSnapshot().get(0).type());
    }

    private EventoHospitalarioDTO event(
            TipoEventoHospitalario type,
            String category,
            Double waitingMinutes,
            LocalDateTime timestamp) {
        return EventoHospitalarioDTO.builder()
                .eventId("evt-" + type)
                .tipoEvento(type)
                .idListaEspera(99L)
                .pacienteId(501L)
                .rut("19333222-6")
                .nombrePaciente("Paciente Prueba SLA")
                .categoriaTriage(category)
                .tiempoEsperaMinutos(waitingMinutes)
                .timestamp(timestamp)
                .build();
    }
}
