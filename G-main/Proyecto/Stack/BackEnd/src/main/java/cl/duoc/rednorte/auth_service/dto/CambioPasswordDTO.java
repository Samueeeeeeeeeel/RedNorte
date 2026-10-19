package cl.duoc.rednorte.auth_service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para la solicitud de cambio de contraseña institucional
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CambioPasswordDTO {

    private String contrasenaActual;
    private String nuevaContrasena;
}
