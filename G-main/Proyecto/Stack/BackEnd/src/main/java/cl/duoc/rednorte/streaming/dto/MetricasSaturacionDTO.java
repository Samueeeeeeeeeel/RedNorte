package cl.duoc.rednorte.streaming.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MetricasSaturacionDTO {
    private LocalDateTime timestamp;
    private int pacientesEnEsperaTotal;
    private int pacientesEnAtencionTotal;
    private Map<String, Integer> desgloseEspera;
    private Map<String, Double> tiemposPromedioEsperaMinutos;
    private CapacidadBoxesDTO capacidadBoxes;
    private int tasaLlegadaUltimos30Min;
    private int tasaLlegadaUltimaHora;
    private int alertasPanicoLisActivas;
    private long totalEventosProcesadosStream;
    private String indiceSaturacion; // NORMAL_VERDE, ALERTA_AMARILLO, CRITICO_ROJO
    private String mensajeAlertaOperativa;
    private List<EventoHospitalarioDTO> ultimosEventosStream;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CapacidadBoxesDTO {
        private int boxesTotales;
        private int boxesOcupados;
        private int boxesReanimacionTotales;
        private int boxesReanimacionOcupados;
        private double porcentajeOcupacion;
        private List<BoxEstadoDTO> detalleBoxes;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BoxEstadoDTO {
        private String boxId;
        private String tipo; // TRIAGE_ENFERMERIA, REANIMACION, URGENCIA_ADULTO, URGENCIA_INFANTIL, PROCEDIMIENTOS, CONSULTA_RAPIDA, GENERAL
        private String nombreTipo;
        private boolean ocupado;
        private String nombrePaciente;
        private String rutPaciente;
        private String categoriaTriage;
        private String medicoAsignado;
        private String medicoDeTurno;
        private String rutMedicoDeTurno;
        private String especialidadMedico;
        private boolean tieneMedicoAsignado;
        private LocalDateTime horaOcupacion;
    }
}

