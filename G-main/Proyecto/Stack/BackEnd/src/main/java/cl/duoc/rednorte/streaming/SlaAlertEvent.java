package cl.duoc.rednorte.streaming;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public record SlaAlertEvent(
        UUID eventId,
        String attentionId,
        String patientId,
        String patientName,
        String category,
        SlaAlertEventType type,
        Instant occurredAt,
        Duration waitedFor,
        Duration threshold,
        long sourceEventOffset) {
}
