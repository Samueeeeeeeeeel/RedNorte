package cl.duoc.rednorte.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * DTO para la creación validada de enlaces (Bindings) entre Colas y Exchanges.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateBindingRequestDTO {

    @NotBlank(message = "El nombre de la cola es obligatorio.")
    @Size(min = 3, max = 120, message = "El nombre de la cola debe tener entre 3 y 120 caracteres.")
    private String queueName;

    @NotBlank(message = "El nombre del exchange es obligatorio.")
    @Size(min = 3, max = 120, message = "El nombre del exchange debe tener entre 3 y 120 caracteres.")
    private String exchangeName;

    @NotBlank(message = "La routing key es obligatoria.")
    @Size(min = 1, max = 150, message = "La routing key debe tener entre 1 y 150 caracteres.")
    private String routingKey;

    private Map<String, Object> arguments;
}
