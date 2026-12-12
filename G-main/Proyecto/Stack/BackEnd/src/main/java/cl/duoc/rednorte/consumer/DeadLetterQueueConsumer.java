package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

@Service
@Slf4j
public class DeadLetterQueueConsumer {

    private static final int MAX_DLQ_HISTORY = 50;
    private final Deque<Map<String, Object>> eventosRecientesDLQ = new ConcurrentLinkedDeque<>();

    /**
     * Escucha mensajes no entregados derivados por DLX hacia queue.notificaciones.email.dlq,
     * registra el detalle técnico (payload + cabecera x-death) en logs e historial en memoria
     * y confirma su recepción con ACK manual.
     */
    @RabbitListener(queues = RabbitMQConfig.QUEUE_NOTIF_DLQ, containerFactory = "rabbitListenerContainerFactory")
    public void procesarMensajeFallidoDLQ(Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            List<Map<String, ?>> xDeathHeader = message.getMessageProperties().getXDeathHeader();
            String payloadStr = new String(message.getBody());

            log.error("🛡️ [DEAD LETTER MONITOR] ── Mensaje no entregable detectado en DLQ ──");
            log.error("🛡️ [DEAD LETTER MONITOR] Contenido del mensaje: {}", payloadStr);

            Map<String, Object> registro = new LinkedHashMap<>();
            registro.put("timestamp", LocalDateTime.now().toString());
            registro.put("queue", RabbitMQConfig.QUEUE_NOTIF_DLQ);
            registro.put("payload", payloadStr);

            if (xDeathHeader != null && !xDeathHeader.isEmpty()) {
                Map<String, ?> primerFallo = xDeathHeader.get(0);
                log.error("🛡️ [DEAD LETTER MONITOR] Causa del descarte (reason): {}", primerFallo.get("reason"));
                log.error("🛡️ [DEAD LETTER MONITOR] Cola de origen: {}", primerFallo.get("queue"));
                log.error("🛡️ [DEAD LETTER MONITOR] Conteo de reintentos: {}", primerFallo.get("count"));
                registro.put("reason", primerFallo.get("reason"));
                registro.put("originQueue", primerFallo.get("queue"));
                registro.put("retryCount", primerFallo.get("count"));
                registro.put("deathTime", primerFallo.get("time"));
            } else {
                registro.put("reason", "direct-or-rejected");
                registro.put("originQueue", "desconocida");
                registro.put("retryCount", 0);
            }

            registrarEnHistorial(registro);

            // Aceptamos el mensaje en la DLQ para registrarlo en el log de auditoría del sistema
            channel.basicAck(deliveryTag, false);
            log.info("🛡️ [DEAD LETTER MONITOR] Mensaje fallido archivado e indexado para revisión técnica.");

        } catch (Exception e) {
            log.error("❌ [DEAD LETTER MONITOR] Error al archivar mensaje DLQ: {}", e.getMessage());
            channel.basicAck(deliveryTag, false);
        }
    }

    private void registrarEnHistorial(Map<String, Object> registro) {
        eventosRecientesDLQ.addFirst(registro);
        while (eventosRecientesDLQ.size() > MAX_DLQ_HISTORY) {
            eventosRecientesDLQ.pollLast();
        }
    }

    public List<Map<String, Object>> obtenerEventosRecientesDLQ() {
        return new ArrayList<>(eventosRecientesDLQ);
    }
}
