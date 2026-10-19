package cl.duoc.rednorte.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para la creación validada de intercambiadores (Exchanges) en RabbitMQ.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateExchangeRequestDTO {

    @NotBlank(message = "El nombre del exchange es obligatorio y no puede estar vacío.")
    @Size(min = 3, max = 120, message = "El nombre del exchange debe tener entre 3 y 120 caracteres.")
    @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El nombre del exchange contiene caracteres no permitidos.")
    private String name;

    @NotBlank(message = "El tipo de exchange es obligatorio (direct, topic, fanout, headers).")
    @Pattern(regexp = "^(?i)(direct|topic|fanout|headers)$", message = "Tipo de exchange inválido. Tipos permitidos: direct, topic, fanout, headers.")
    private String type;

    @Builder.Default
    private Boolean durable = true;

    @Builder.Default
    private Boolean autoDelete = false;
}
