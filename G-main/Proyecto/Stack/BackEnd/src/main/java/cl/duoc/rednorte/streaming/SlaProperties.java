package cl.duoc.rednorte.streaming;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "rednorte.streaming.sla")
public class SlaProperties {

    private boolean enabled = false;
    private String consumerName = "sla-alert-engine-v1";
    private Map<String, Duration> thresholds = defaultThresholds();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getConsumerName() {
        return consumerName;
    }

    public void setConsumerName(String consumerName) {
        this.consumerName = consumerName;
    }

    public Map<String, Duration> getThresholds() {
        return thresholds;
    }

    public void setThresholds(Map<String, Duration> thresholds) {
        this.thresholds = thresholds;
    }

    public Duration thresholdFor(String category) {
        if (category == null || category.isBlank()) {
            throw new IllegalArgumentException("La categoria SLA es obligatoria");
        }

        Duration threshold = thresholds.get(category.trim().toUpperCase(Locale.ROOT));
        if (threshold == null) {
            throw new IllegalArgumentException("No existe umbral SLA para la categoria " + category);
        }
        return threshold;
    }

    private static Map<String, Duration> defaultThresholds() {
        Map<String, Duration> defaults = new LinkedHashMap<>();
        defaults.put("C1", Duration.ofMinutes(5));
        defaults.put("C2", Duration.ofMinutes(30));
        defaults.put("C3", Duration.ofMinutes(90));
        defaults.put("C4", Duration.ofMinutes(180));
        defaults.put("C5", Duration.ofMinutes(240));
        return defaults;
    }
}
