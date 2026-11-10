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
public class EventoHospitalarioDTO {
    private String eventId;
    private TipoEventoHospitalario tipoEvento;
    private Long idListaEspera;
    private Long pacienteId;
    private String rut;
    private String nombrePaciente;
    private String boxId;
    private String categoriaTriage;        // C1, C2, C3, C4, C5
    private String nivelUrgencia;          // ALTA, MEDIA, BAJA
    private Double tiempoEsperaMinutos;
    private String profesionalResponsable;
    private String detalle;
    private LocalDateTime timestamp;
}

