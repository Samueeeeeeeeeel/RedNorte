package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class DeadLetterQueueConsumer {

    // Descomentar si se desea procesamiento automático en logs.
    // Comentado para permitir ver y retener los mensajes fallidos en la interfaz web de RabbitMQ:
    // @RabbitListener(queues = RabbitMQConfig.QUEUE_NOTIF_DLQ, containerFactory = "rabbitListenerContainerFactory")
    public void procesarMensajeFallidoDLQ(Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            List<Map<String, ?>> xDeathHeader = message.getMessageProperties().getXDeathHeader();
            String payloadStr = new String(message.getBody());

            log.error("🛡️ [DEAD LETTER MONITOR] ── Mensaje no entregable detectado en DLQ ──");
            log.error("🛡️ [DEAD LETTER MONITOR] Contenido del mensaje: {}", payloadStr);
            
            if (xDeathHeader != null && !xDeathHeader.isEmpty()) {
                Map<String, ?> primerFallo = xDeathHeader.get(0);
                log.error("🛡️ [DEAD LETTER MONITOR] Causa del descarte (reason): {}", primerFallo.get("reason"));
                log.error("🛡️ [DEAD LETTER MONITOR] Cola de origen: {}", primerFallo.get("queue"));
                log.error("🛡️ [DEAD LETTER MONITOR] Conteo de reintentos: {}", primerFallo.get("count"));
            }

            // Aceptamos el mensaje en la DLQ para registrarlo en el log de auditoría del sistema
            channel.basicAck(deliveryTag, false);
            log.info("🛡️ [DEAD LETTER MONITOR] Mensaje fallido archivado e indexado para revisión técnica.");

        } catch (Exception e) {
            log.error("❌ [DEAD LETTER MONITOR] Error al archivar mensaje DLQ: {}", e.getMessage());
            channel.basicAck(deliveryTag, false);
        }
    }
}
