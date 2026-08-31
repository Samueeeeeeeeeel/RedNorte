package cl.duoc.rednorte.auth_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

/**
 * DTO para representar usuarios institucionales y cuentas en el directorio del Administrador.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UsuarioResponseDTO {
    private Long idUsuario;
    private String rut;
    private String nombre;
    private String email;
    private Boolean estado;
    private String especialidad;
    private Set<String> roles;
}
