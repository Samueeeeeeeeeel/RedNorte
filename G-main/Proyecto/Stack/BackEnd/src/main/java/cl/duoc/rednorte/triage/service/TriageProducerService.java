package cl.duoc.rednorte.triage.service;

import cl.duoc.rednorte.triage.config.RabbitMQConfig;
import cl.duoc.rednorte.triage.dto.TicketTriageMensajeDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TriageProducerService {

    private static final Logger log = LoggerFactory.getLogger(TriageProducerService.class);

    @Autowired(required = false)
    private RabbitTemplate rabbitTemplate;

    public void publicarTicketTriage(TicketTriageMensajeDTO ticket) {
        if (ticket == null) {
            return;
        }

        int prioridad = calcularPrioridadNumerica(ticket.getEscalaTriage(), ticket.getNivelUrgencia());
        ticket.setPrioridadRabbitMQ(prioridad);

        try {
            if (rabbitTemplate != null) {
                rabbitTemplate.convertAndSend(
                        RabbitMQConfig.EXCHANGE_NAME,
                        RabbitMQConfig.ROUTING_KEY,
                        ticket,
                        message -> {
                            message.getMessageProperties().setPriority(prioridad);
                            return message;
                        }
                );
                log.info(" [RABBITMQ] Ticket #{} publicado con prioridad {} (Escala: {}) para paciente RUT: {}",
                        ticket.getIdListaEspera(), prioridad, ticket.getEscalaTriage(), ticket.getRutPaciente());
            } else {
                log.warn(" [RABBITMQ] RabbitTemplate no disponible. Ticket #{} guardado en BD únicamente.", ticket.getIdListaEspera());
            }
        } catch (Exception e) {
            log.error(" [RABBITMQ ERROR] No se pudo publicar el ticket #{} a la cola: {}. El registro permanece en BD.",
                    ticket.getIdListaEspera(), e.getMessage());
        }
    }

    private int calcularPrioridadNumerica(String escalaTriage, String nivelUrgencia) {
        if (escalaTriage != null) {
            switch (escalaTriage.toUpperCase().trim()) {
                case "C1": return 5; // Riesgo vital inmediato
                case "C2": return 4; // Emergencia
                case "C3": return 3; // Urgencia
                case "C4": return 2; // Prioritario
                case "C5": return 1; // No urgente
                default: break;
            }
        }

        if (nivelUrgencia != null) {
            switch (nivelUrgencia.toUpperCase().trim()) {
                case "ALTA": return 4;
                case "MEDIA": return 3;
                case "BAJA": return 2;
                default: return 3;
            }
        }

        return 3;
    }
}
