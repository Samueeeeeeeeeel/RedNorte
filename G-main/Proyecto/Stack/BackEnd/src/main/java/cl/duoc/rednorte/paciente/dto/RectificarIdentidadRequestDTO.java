package cl.duoc.rednorte.paciente.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RectificarIdentidadRequestDTO {

    @NotBlank(message = "El nuevo nombre no puede estar vacío")
    private String nuevoNombre;

    @NotBlank(message = "El motivo de la rectificación es obligatorio para efectos de auditoría médica/legal")
    private String motivo;
}
