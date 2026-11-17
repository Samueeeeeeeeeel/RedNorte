package cl.duoc.rednorte.streaming.controller;

import cl.duoc.rednorte.streaming.SlaAlertEvent;
import cl.duoc.rednorte.streaming.SlaCaseState;
import cl.duoc.rednorte.streaming.SlaProperties;
import cl.duoc.rednorte.streaming.service.SlaStreamConsumer;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/streaming/sla")
public class SlaAlertController {

    private final SlaStreamConsumer consumer;
    private final SlaProperties properties;

    public SlaAlertController(SlaStreamConsumer consumer, SlaProperties properties) {
        this.consumer = consumer;
        this.properties = properties;
    }

    @GetMapping("/status")
    public SlaStatusResponse status() {
        List<SlaCaseState> activeCases = consumer.activeCasesSnapshot()
                .values()
                .stream()
                .sorted((left, right) -> left.waitingSince().compareTo(right.waitingSince()))
                .toList();
        List<SlaAlertEvent> recentAlerts = consumer.recentAlertsSnapshot();

        return new SlaStatusResponse(
                properties.isEnabled(),
                properties.getConsumerName(),
                activeCases.size(),
                recentAlerts.size(),
                activeCases,
                recentAlerts,
                Instant.now());
    }

    public record SlaStatusResponse(
            boolean enabled,
            String consumerName,
            int activeCaseCount,
            int recentAlertCount,
            List<SlaCaseState> activeCases,
            List<SlaAlertEvent> recentAlerts,
            Instant generatedAt) {
    }
}
