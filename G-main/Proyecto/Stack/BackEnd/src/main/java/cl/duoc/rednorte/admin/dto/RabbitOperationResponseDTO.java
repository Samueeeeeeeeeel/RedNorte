package cl.duoc.rednorte.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO estandarizado para respuestas de éxito o confirmación de operaciones AMQP.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RabbitOperationResponseDTO {
    private boolean success;
    private String message;
    private String resource;
    private Object data;

    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();
}
