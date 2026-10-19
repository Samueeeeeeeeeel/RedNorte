package cl.duoc.rednorte.producer.dto;

import java.io.Serializable;
import java.time.LocalDateTime;

public record AuditLogDTO(
    String modulo,
    String accion,
    String rutPaciente,
    String usuarioEjecutor,
    String detalle,
    LocalDateTime timestamp
) implements Serializable {}
