package cl.duoc.rednorte.producer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.producer.dto.NotificationEmailDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationProducer {

    private final RabbitTemplate rabbitTemplate;

    public void enviarNotificacionEmail(NotificationEmailDTO payload) {
        String subTipo = payload.tipoNotificacion() != null ? payload.tipoNotificacion().toLowerCase() : "general";
        String routingKey = "notif.email." + subTipo;
        
        log.info("📧 [AMQP Producer] Encolando notificación email a [{}] con Routing Key: {} para: {}", 
                 RabbitMQConfig.NOTIF_EXCHANGE, routingKey, payload.destinatario());
        rabbitTemplate.convertAndSend(RabbitMQConfig.NOTIF_EXCHANGE, routingKey, payload);
    }
}
