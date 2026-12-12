package cl.duoc.rednorte.admin.dto;

import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para modificar dinámicamente los parámetros de retención de un Stream en el clúster RabbitMQ.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateStreamConfigRequestDTO {

    @Min(value = 1048576, message = "maxLengthBytes debe ser al menos 1 MB (1048576 bytes).")
    private Long maxLengthBytes;

    @Min(value = 60, message = "maxAgeSeconds debe ser al menos 60 segundos.")
    private Long maxAgeSeconds;
}
