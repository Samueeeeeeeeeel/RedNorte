package cl.duoc.rednorte.producer.dto;

import java.io.Serializable;
import java.time.LocalDateTime;

public record TriageEventDTO(
    Long idListaEspera,
    String rutPaciente,
    String nombrePaciente,
    String nivelUrgencia,
    String categoriaManchester,
    String boxDestino,
    String medicoAsignado,
    String signosVitales,
    String observaciones,
    LocalDateTime timestamp
) implements Serializable {}
