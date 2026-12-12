package cl.duoc.rednorte.admin.service;

import cl.duoc.rednorte.admin.dto.CreateBindingRequestDTO;
import cl.duoc.rednorte.admin.dto.CreateExchangeRequestDTO;
import cl.duoc.rednorte.admin.dto.CreateQueueRequestDTO;
import cl.duoc.rednorte.admin.dto.QueueDetailResponseDTO;

/**
 * Interfaz de servicio que encapsula completamente la lógica de administración del Broker RabbitMQ.
 * Cumple con el Criterio 7 de la rúbrica oficial (RabbitAdminService).
 */
public interface RabbitAdminService {

    /**
     * Declara dinámicamente una nueva cola en RabbitMQ con soporte para TTL y DLX/DLQ.
     */
    QueueDetailResponseDTO createQueue(CreateQueueRequestDTO request);

    /**
     * Elimina una cola existente en el broker.
     */
    boolean deleteQueue(String queueName, boolean ifUnused, boolean ifEmpty);

    /**
     * Purga (vacía) todos los mensajes acumulados en una cola sin eliminar su estructura.
     * Retorna la cantidad de mensajes purgados.
     */
    int purgeQueue(String queueName);

    /**
     * Consulta el estado en vivo, cantidad de mensajes y consumidores de una cola.
     */
    QueueDetailResponseDTO getQueueDetails(String queueName);

    /**
     * Declara dinámicamente un intercambiador (Exchange) según su tipo (topic, direct, fanout, headers).
     */
    void createExchange(CreateExchangeRequestDTO request);

    /**
     * Crea un enlace (Binding) entre una cola y un exchange con su routing key.
     */
    void createBinding(CreateBindingRequestDTO request);

    /**
     * Elimina un exchange existente en el broker RabbitMQ.
     */
    boolean deleteExchange(String exchangeName);

    /**
     * Elimina el enlace (Binding) entre una cola y un exchange.
     */
    void deleteBinding(CreateBindingRequestDTO request);
}
