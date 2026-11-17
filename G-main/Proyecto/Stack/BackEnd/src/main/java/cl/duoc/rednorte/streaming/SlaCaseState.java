package cl.duoc.rednorte.streaming;

import java.time.Duration;
import java.time.Instant;

public record SlaCaseState(
        String attentionId,
        String patientId,
        String patientName,
        String category,
        Instant waitingSince,
        Duration threshold,
        SlaCaseStatus status,
        Instant lastUpdatedAt,
        long lastProcessedOffset) {
}
