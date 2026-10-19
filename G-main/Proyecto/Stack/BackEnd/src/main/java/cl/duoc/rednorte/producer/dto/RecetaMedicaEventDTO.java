package cl.duoc.rednorte.producer.dto;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

public record RecetaMedicaEventDTO(
    Long idListaEspera,
    String rutPaciente,
    String nombrePaciente,
    String emailPaciente,
    String medicoTratante,
    String diagnosticoCIE10,
    List<FarmacoItemDTO> medicamentos,
    String indicaciones,
    LocalDateTime fechaAlta
) implements Serializable {

    public record FarmacoItemDTO(
        String principioActivo,
        String dosis,
        String frecuencia
    ) implements Serializable {}
}
