package cl.duoc.rednorte.triage.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReporteEstadisticasDTO {

    private long totalPacientes;
    private long pacientesActivos;
    private long totalEnEspera;
    private long totalEnAtencion;
    private long totalAtendidos;
    private double tiempoPromedioEsperaMinutos;

    private Map<String, Long> distribucionPorUrgencia;
    private Map<String, Long> distribucionPorPrevision;
    private Map<String, Long> distribucionPorEspecialidad;
    private Map<String, Long> distribucionPorSexo;
}
