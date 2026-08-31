package cl.duoc.rednorte.triage.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class IngresoTriageDTO {

    @NotBlank(message = "El RUT del paciente es obligatorio")
    private String rutPaciente;

    @NotBlank(message = "La especialidad es obligatoria")
    private String especialidad;

    @NotBlank(message = "El nivel de urgencia es obligatorio (ALTA, MEDIA, BAJA)")
    private String nivelUrgencia;

    private String motivoConsulta;
    private String medicoTratante;
}
