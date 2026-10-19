package cl.duoc.rednorte.datos_clinicos.dto;

import jakarta.validation.Valid;
import lombok.Data;

@Data
public class DatosClinicosUpdateRequestDTO {
    private String prevision;
    private String email; 
    private String sexoBiologico;
    
    @Valid
    private DatosClinicosDTO datosClinicosSensibles;
}