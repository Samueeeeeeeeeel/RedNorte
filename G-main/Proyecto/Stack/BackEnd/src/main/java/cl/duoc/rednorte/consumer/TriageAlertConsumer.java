package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.producer.dto.TriageEventDTO;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
@Slf4j
public class TriageAlertConsumer {

    @RabbitListener(queues = RabbitMQConfig.QUEUE_TRIAGE_CRITICO, containerFactory = "rabbitListenerContainerFactory")
    public void procesarAlertaCritica(TriageEventDTO payload, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            log.warn("🚨 [SHOCK ROOM ALERT] ¡EMERGENCIA VITAL! Paciente: {} (RUT: {}) clasificado en Manchester [{}]", 
                     payload.nombrePaciente(), payload.rutPaciente(), payload.categoriaManchester());
            log.warn("🚨 [SHOCK ROOM ALERT] Box asignado: {} | Signos Vitales: {}", 
                     payload.boxDestino(), payload.signosVitales());

            // Confirmar procesamiento de la alerta
            channel.basicAck(deliveryTag, false);
            log.info("✅ [SHOCK ROOM ALERT] Alerta médica confirmada (ACK).");

        } catch (Exception e) {
            log.error("❌ [SHOCK ROOM ALERT] Error procesando alerta crítica: {}", e.getMessage());
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
