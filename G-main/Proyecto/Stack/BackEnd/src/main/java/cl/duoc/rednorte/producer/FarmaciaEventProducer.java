package cl.duoc.rednorte.producer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class FarmaciaEventProducer {

    private final RabbitTemplate rabbitTemplate;

    public void emitirRecetaAlta(RecetaMedicaEventDTO payload) {
        boolean tieneMedicamentos = payload.medicamentos() != null && !payload.medicamentos().isEmpty();
        String routingKey = tieneMedicamentos ? "farmacia.receta.emitida" : "farmacia.alta.epicrisis";
        
        log.info("💊 [AMQP Producer] Publicando {} a [{}] con Routing Key: {}", 
                 tieneMedicamentos ? "Receta Médica & Epicrisis" : "Epicrisis de Alta Médica (Sin Fármacos)",
                 RabbitMQConfig.FARMACIA_EXCHANGE, routingKey);
        rabbitTemplate.convertAndSend(RabbitMQConfig.FARMACIA_EXCHANGE, routingKey, payload);
    }
}
