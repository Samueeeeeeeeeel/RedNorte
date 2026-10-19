package cl.duoc.rednorte.producer.dto;

import java.io.Serializable;
import java.time.LocalDateTime;

public record NotificationEmailDTO(
    String tipoNotificacion,
    String destinatario,
    String nombreDestinatario,
    String asunto,
    String cuerpoTexto,
    String codigoOtp,
    LocalDateTime fechaEmision
) implements Serializable {
    public NotificationEmailDTO(String tipoNotificacion, String destinatario, String nombreDestinatario, String asunto, String cuerpoTexto) {
        this(tipoNotificacion, destinatario, nombreDestinatario, asunto, cuerpoTexto, null, LocalDateTime.now());
    }
}
