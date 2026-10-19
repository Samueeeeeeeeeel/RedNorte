package cl.duoc.rednorte.auditoria.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "auditoria_clinica")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditoriaClinica {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long idAuditoria;

    @Column(nullable = false, length = 100)
    private String modulo;

    @Column(nullable = false, length = 100)
    private String accion;

    @Column(length = 20)
    private String rutAfectado;

    @Column(length = 150)
    private String usuarioResponsable;

    @Column(columnDefinition = "TEXT")
    private String detalle;

    @Column(nullable = false)
    private LocalDateTime fechaRegistro;

    @PrePersist
    public void prePersist() {
        if (this.fechaRegistro == null) {
            this.fechaRegistro = LocalDateTime.now();
        }
    }
}
