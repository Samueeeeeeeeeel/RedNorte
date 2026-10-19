package cl.duoc.rednorte.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * DTO que expone detalles, métricas y configuración de una cola en RabbitMQ.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QueueDetailResponseDTO {
    private String name;
    private Boolean durable;
    private Boolean exclusive;
    private Boolean autoDelete;
    private Integer messageCount;
    private Integer consumerCount;
    private Map<String, Object> arguments;
    private String status;
}
