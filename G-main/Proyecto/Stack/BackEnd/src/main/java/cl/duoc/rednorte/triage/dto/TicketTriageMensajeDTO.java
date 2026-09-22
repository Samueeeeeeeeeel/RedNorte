package cl.duoc.rednorte.triage.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TicketTriageMensajeDTO implements Serializable {

    private Long idListaEspera;
    private Long idPaciente;
    private String rutPaciente;
    private String nombrePaciente;
    private String especialidad;
    
    // Escala clínica C1 (Riesgo vital) a C5 (No urgente)
    private String escalaTriage;
    private String nivelUrgencia;
    private Integer prioridadRabbitMQ;

    // Signos vitales tomados en Triage por la Enfermera
    private String presionArterial;
    private Integer frecuenciaCardiaca;
    private Double temperatura;
    private Integer saturacionOxigeno;

    private String motivoConsulta;
    private String enfermeraResponsable;
    private String medicoTratante;
    private LocalDateTime fechaIngreso;
}
