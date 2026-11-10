package cl.duoc.rednorte.streaming.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EscalamientoTriageEventDTO {
    private String escalamientoId;
    private String sourceEventId;
    private Long idListaEspera;
    private Long pacienteId;
    private String rutPaciente;
    private String nombrePaciente;
    private String prioridadPrevia;
    private String prioridadNueva;
    private String codigoExamen;
    private String nombreExamen;
    private Double valorMedido;
    private String unidadMedida;
    private String motivoEscalamiento;
    private String hallazgoCritico;
    private String boxSugerido;
    private String tecnologoValidador;
    private LocalDateTime timestamp;
}

