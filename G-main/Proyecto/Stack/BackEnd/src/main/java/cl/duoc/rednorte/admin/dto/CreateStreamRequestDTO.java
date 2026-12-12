package cl.duoc.rednorte.admin.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para la creación validada de Streams (Append-Only Logs) en el clúster RabbitMQ Streams.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateStreamRequestDTO {

    @NotBlank(message = "El nombre del stream es obligatorio y no puede estar vacío.")
    @Size(min = 3, max = 120, message = "El nombre del stream debe tener entre 3 y 120 caracteres.")
    @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "El nombre del stream solo puede contener letras, números, puntos, guiones y guiones bajos.")
    private String name;

    @Min(value = 1048576, message = "maxLengthBytes debe ser al menos 1 MB (1048576 bytes).")
    @Builder.Default
    private Long maxLengthBytes = 104_857_600L;

    @Min(value = 60, message = "maxAgeSeconds debe ser al menos 60 segundos.")
    @Builder.Default
    private Long maxAgeSeconds = 604_800L;

    @Min(value = 1048576, message = "maxSegmentSizeBytes debe ser al menos 1 MB (1048576 bytes).")
    @Builder.Default
    private Long maxSegmentSizeBytes = 52_428_800L;
}
