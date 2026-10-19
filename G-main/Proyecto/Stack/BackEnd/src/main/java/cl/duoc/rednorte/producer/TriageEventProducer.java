package cl.duoc.rednorte.producer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.producer.dto.TriageEventDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class TriageEventProducer {

    private final RabbitTemplate rabbitTemplate;

    public void publicarEvaluacionTriage(TriageEventDTO payload) {
        String manchester = payload.categoriaManchester() != null ? payload.categoriaManchester().toLowerCase() : "c3";
        String prioridad = ("c1".equals(manchester) || "c2".equals(manchester)) ? "critico" : "estandar";
        String routingKey = String.format("triage.%s.%s", prioridad, manchester);

        log.info("🚑 [AMQP Producer] Publicando evento Triage a [{}] con Routing Key: {}", 
                 RabbitMQConfig.TRIAGE_EXCHANGE, routingKey);
        rabbitTemplate.convertAndSend(RabbitMQConfig.TRIAGE_EXCHANGE, routingKey, payload);
    }
}
