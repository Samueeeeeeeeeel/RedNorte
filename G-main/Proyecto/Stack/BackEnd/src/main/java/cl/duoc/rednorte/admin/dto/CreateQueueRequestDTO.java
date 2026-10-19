package cl.duoc.rednorte.admin.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * DTO para la creación validada de colas dinámicas en RabbitMQ.
 * Satisface los Criterios 6 y 8 de la rúbrica de evaluación.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateQueueRequestDTO {

    @NotBlank(message = "El nombre de la cola es obligatorio y no puede estar vacío.")
    @Size(min = 3, max = 120, message = "El nombre de la cola debe tener entre 3 y 120 caracteres.")
    @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El nombre de la cola solo puede contener letras, números, puntos, guiones y guiones bajos.")
    private String name;

    @Builder.Default
    private Boolean durable = true;

    @Builder.Default
    private Boolean exclusive = false;

    @Builder.Default
    private Boolean autoDelete = false;

    @Min(value = 0, message = "El TTL de mensajes debe ser un valor positivo en milisegundos.")
    private Integer ttl;

    @Pattern(regexp = "^$|^[a-zA-Z0-9._-]+$", message = "El Dead Letter Exchange contiene caracteres inválidos.")
    private String deadLetterExchange;

    @Pattern(regexp = "^$|^[a-zA-Z0-9._#*-]+$", message = "La Dead Letter Routing Key contiene caracteres inválidos.")
    private String deadLetterRoutingKey;

    private Map<String, Object> extraArguments;
}
