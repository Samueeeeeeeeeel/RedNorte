package cl.duoc.rednorte.datos_clinicos.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Modelo para registrar fármacos habituales por principio activo con posología estructurada.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FarmacoHabitual {
    private String principioActivo;
    private String dosis;
    private String frecuencia;
}
