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

    // Especialidad es opcional en el ingreso; la asigna la enfermera durante la clasificación
    private String especialidad;

    @NotBlank(message = "El nivel de urgencia es obligatorio (ALTA, MEDIA, BAJA)")
    private String nivelUrgencia;

    private String escalaTriage; // C1, C2, C3, C4, C5
    private String presionArterial; // ej. 120/80
    private Integer frecuenciaCardiaca;
    private Double temperatura;
    private Integer saturacionOxigeno;
    private String enfermeraResponsable;

    private String motivoConsulta;
    private String medicoTratante;
}
