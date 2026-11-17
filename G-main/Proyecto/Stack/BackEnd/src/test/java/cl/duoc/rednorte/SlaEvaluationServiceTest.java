package cl.duoc.rednorte;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import cl.duoc.rednorte.streaming.SlaCaseState;
import cl.duoc.rednorte.streaming.SlaCaseStatus;
import cl.duoc.rednorte.streaming.SlaEvaluationService;
import cl.duoc.rednorte.streaming.SlaProperties;

class SlaEvaluationServiceTest {

    private SlaEvaluationService service;
    private Instant waitingSince;

    @BeforeEach
    void setUp() {
        service = new SlaEvaluationService(new SlaProperties());
        waitingSince = Instant.parse("2026-11-14T00:00:00Z");
    }

    @Test
    void keepsC3WithinSlaBeforeNinetyMinutes() {
        SlaCaseState state = evaluate("C3", 89, 10L);
        assertEquals(SlaCaseStatus.WAITING_WITHIN_SLA, state.status());
        assertEquals(Duration.ofMinutes(90), state.threshold());
    }

    @Test
    void marksC3ExceededAtExactlyNinetyMinutes() {
        SlaCaseState state = evaluate("C3", 90, 11L);
        assertEquals(SlaCaseStatus.SLA_EXCEEDED, state.status());
    }

    @Test
    void recalculatesWhenPatientIsRecategorizedToC1() {
        SlaCaseState c3 = evaluate("C3", 60, 12L);
        SlaCaseState c1 = service.recategorize(
                c3, "C1", waitingSince.plus(Duration.ofMinutes(60)), 13L);
        assertEquals("C1", c1.category());
        assertEquals(Duration.ofMinutes(5), c1.threshold());
        assertEquals(SlaCaseStatus.SLA_EXCEEDED, c1.status());
    }

    @Test
    void resolvesAnActiveCase() {
        SlaCaseState active = evaluate("C3", 30, 14L);
        SlaCaseState resolved = service.resolve(
                active, waitingSince.plus(Duration.ofMinutes(35)), 15L);
        assertEquals(SlaCaseStatus.RESOLVED, resolved.status());
        assertEquals(15L, resolved.lastProcessedOffset());
    }

    @Test
    void rejectsEvaluationBeforeWaitingStarted() {
        assertThrows(IllegalArgumentException.class, () ->
                service.evaluateWaiting(
                        "ATT-1", "PAT-1", "Paciente Prueba", "C3",
                        waitingSince, waitingSince.minusSeconds(1), 16L));
    }

    private SlaCaseState evaluate(String category, long minutes, long offset) {
        return service.evaluateWaiting(
                "ATT-1", "PAT-1", "Paciente Prueba", category,
                waitingSince, waitingSince.plus(Duration.ofMinutes(minutes)), offset);
    }
}
