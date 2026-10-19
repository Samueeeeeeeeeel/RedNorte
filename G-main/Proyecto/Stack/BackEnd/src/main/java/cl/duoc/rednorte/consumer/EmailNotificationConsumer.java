package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.producer.dto.NotificationEmailDTO;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailNotificationConsumer {

    private final JavaMailSender mailSender;

    @RabbitListener(queues = RabbitMQConfig.QUEUE_NOTIF_EMAIL, containerFactory = "rabbitListenerContainerFactory")
    public void procesarEmail(NotificationEmailDTO payload, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            log.info("📧 [AMQP Consumer] Procesando envío asíncrono de correo a: {} (Tipo: {})", 
                     payload.destinatario(), payload.tipoNotificacion());

            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setTo(payload.destinatario());
            mail.setSubject(payload.asunto());
            mail.setText(payload.cuerpoTexto());
            mailSender.send(mail);

            // Manual ACK confirmando recepción y procesamiento exitoso
            channel.basicAck(deliveryTag, false);
            log.info("✅ [AMQP Consumer] Correo enviado y confirmado (ACK) exitosamente a: {}", payload.destinatario());

        } catch (Exception e) {
            log.error("❌ [AMQP Consumer] Error enviando correo a {}: {}", payload.destinatario(), e.getMessage());
            
            // Requeue = false redirige automáticamente el mensaje al Dead Letter Exchange (DLX -> DLQ)
            channel.basicNack(deliveryTag, false, false);
            log.warn("⚠️ [AMQP Consumer] Mensaje rechazado y enrutado a la Dead Letter Queue (DLQ): {}", 
                     RabbitMQConfig.QUEUE_NOTIF_DLQ);
        }
    }
}
