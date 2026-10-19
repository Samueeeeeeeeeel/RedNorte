package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.auditoria.model.AuditoriaClinica;
import cl.duoc.rednorte.auditoria.repository.AuditoriaClinicaRepository;
import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.producer.dto.AuditLogDTO;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditLogConsumer {

    private final AuditoriaClinicaRepository auditoriaRepository;

    @RabbitListener(queues = RabbitMQConfig.QUEUE_AUDIT_LOGS, containerFactory = "rabbitListenerContainerFactory")
    public void procesarLogAuditoria(AuditLogDTO payload, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            log.info("⚖️ [AUDITORIA CONSUMER] Recibiendo evento AMQP: Modulo={} | Accion={} | RUT={}", 
                     payload.modulo(), payload.accion(), payload.rutPaciente());

            AuditoriaClinica logEntity = AuditoriaClinica.builder()
                    .modulo(payload.modulo() != null ? payload.modulo() : "SISTEMA")
                    .accion(payload.accion() != null ? payload.accion() : "ACCION_CLINICA")
                    .rutAfectado(payload.rutPaciente())
                    .usuarioResponsable(payload.usuarioEjecutor() != null ? payload.usuarioEjecutor() : "Sistema")
                    .detalle(payload.detalle())
                    .fechaRegistro(payload.timestamp() != null ? payload.timestamp() : LocalDateTime.now())
                    .build();

            auditoriaRepository.save(logEntity);

            // Confirmar procesamiento exitoso en la cola
            channel.basicAck(deliveryTag, false);
            log.info("✅ [AUDITORIA CONSUMER] Registro de auditoría persistido en MySQL y confirmado (ACK).");

        } catch (Exception e) {
            log.error("❌ [AUDITORIA CONSUMER] Error persistiendo auditoría: {}", e.getMessage());
            // En caso de fallo transitorio, requeue = true
            channel.basicNack(deliveryTag, false, true);
        }
    }
}
