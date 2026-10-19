package cl.duoc.rednorte.triage.dto;

import cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO.FarmacoItemDTO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AtencionTriageDTO {

    private String diagnostico;
    private String observaciones;
    private String medicoTratante;
    private String indicaciones;
    private List<FarmacoItemDTO> farmacos;
}

