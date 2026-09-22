package cl.duoc.rednorte.triage.service;

import cl.duoc.rednorte.triage.config.RabbitMQConfig;
import cl.duoc.rednorte.triage.dto.TicketTriageMensajeDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

@Service
public class TriageConsumerService {

    private static final Logger log = LoggerFactory.getLogger(TriageConsumerService.class);

    // Listener para monitoreo y auditoría de eventos de cola médica
    @RabbitListener(queues = RabbitMQConfig.QUEUE_NAME)
    public void consumirTicketTriage(TicketTriageMensajeDTO ticket) {
        if (ticket != null) {
            log.info(" [RABBITMQ CONSUMER] Ticket #{} encolado y listo para atención médica: Paciente={}, Prioridad={}, Escala={}",
                    ticket.getIdListaEspera(), ticket.getNombrePaciente(), ticket.getPrioridadRabbitMQ(), ticket.getEscalaTriage());
        }
    }
}
