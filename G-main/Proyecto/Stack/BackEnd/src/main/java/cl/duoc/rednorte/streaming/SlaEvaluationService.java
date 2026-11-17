package cl.duoc.rednorte.streaming;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

import org.springframework.stereotype.Service;

@Service
public class SlaEvaluationService {

    private final SlaProperties properties;

    public SlaEvaluationService(SlaProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties is required");
    }

    public SlaCaseState evaluateWaiting(
            String attentionId,
            String patientId,
            String patientName,
            String category,
            Instant waitingSince,
            Instant evaluatedAt,
            long sourceEventOffset) {

        String normalizedAttentionId = requireText(attentionId, "attentionId");
        String normalizedPatientId = requireText(patientId, "patientId");
        String normalizedPatientName = requireText(patientName, "patientName");
        String normalizedCategory = normalizeCategory(category);
        Instant start = Objects.requireNonNull(waitingSince, "waitingSince is required");
        Instant evaluation = Objects.requireNonNull(evaluatedAt, "evaluatedAt is required");

        Duration waited = Duration.between(start, evaluation);
        if (waited.isNegative()) {
            throw new IllegalArgumentException("evaluatedAt cannot be before waitingSince");
        }

        Duration threshold = properties.thresholdFor(normalizedCategory);
        SlaCaseStatus status = waited.compareTo(threshold) >= 0
                ? SlaCaseStatus.SLA_EXCEEDED
                : SlaCaseStatus.WAITING_WITHIN_SLA;

        return new SlaCaseState(
                normalizedAttentionId,
                normalizedPatientId,
                normalizedPatientName,
                normalizedCategory,
                start,
                threshold,
                status,
                evaluation,
                sourceEventOffset);
    }

    public SlaCaseState recategorize(
            SlaCaseState current,
            String newCategory,
            Instant evaluatedAt,
            long sourceEventOffset) {

        SlaCaseState state = Objects.requireNonNull(current, "current state is required");
        return evaluateWaiting(
                state.attentionId(),
                state.patientId(),
                state.patientName(),
                newCategory,
                state.waitingSince(),
                evaluatedAt,
                sourceEventOffset);
    }

    public SlaCaseState resolve(
            SlaCaseState current,
            Instant resolvedAt,
            long sourceEventOffset) {

        SlaCaseState state = Objects.requireNonNull(current, "current state is required");
        Instant resolution = Objects.requireNonNull(resolvedAt, "resolvedAt is required");
        if (resolution.isBefore(state.waitingSince())) {
            throw new IllegalArgumentException("resolvedAt cannot be before waitingSince");
        }

        return new SlaCaseState(
                state.attentionId(),
                state.patientId(),
                state.patientName(),
                state.category(),
                state.waitingSince(),
                state.threshold(),
                SlaCaseStatus.RESOLVED,
                resolution,
                sourceEventOffset);
    }

    public Duration waitedFor(SlaCaseState state, Instant evaluatedAt) {
        SlaCaseState current = Objects.requireNonNull(state, "state is required");
        Instant evaluation = Objects.requireNonNull(evaluatedAt, "evaluatedAt is required");
        Duration waited = Duration.between(current.waitingSince(), evaluation);
        if (waited.isNegative()) {
            throw new IllegalArgumentException("evaluatedAt cannot be before waitingSince");
        }
        return waited;
    }

    private String normalizeCategory(String category) {
        return requireText(category, "category").toUpperCase(Locale.ROOT);
    }

    private String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required");
        }
        return value.trim();
    }
}
