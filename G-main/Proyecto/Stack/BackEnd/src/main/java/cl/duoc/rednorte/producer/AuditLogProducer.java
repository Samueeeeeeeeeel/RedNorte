package cl.duoc.rednorte.producer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.producer.dto.AuditLogDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditLogProducer {

    private final RabbitTemplate rabbitTemplate;

    public void registrarAuditoria(AuditLogDTO payload) {
        log.info("⚖️ [AMQP Producer] Emitiendo log de auditoría clínica a [{}] - Acción: {}", 
                 RabbitMQConfig.AUDIT_EXCHANGE, payload.accion());
        rabbitTemplate.convertAndSend(RabbitMQConfig.AUDIT_EXCHANGE, "", payload);
    }
}
