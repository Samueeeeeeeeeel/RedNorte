package cl.duoc.rednorte.triage.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AtencionTriageDTO {

    private String diagnostico;
    private String observaciones;
    private String medicoTratante;
}
