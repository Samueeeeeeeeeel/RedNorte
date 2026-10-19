package cl.duoc.rednorte.farmacia.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "dispensacion_recetas")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DispensacionReceta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long idDispensacion;

    private Long idListaEspera;

    @Column(nullable = false, length = 20)
    private String rutPaciente;

    @Column(nullable = false, length = 150)
    private String nombrePaciente;

    @Column(length = 150)
    private String emailPaciente;

    @Column(length = 150)
    private String medicoTratante;

    @Column(length = 250)
    private String diagnostico;

    @Column(columnDefinition = "TEXT")
    private String farmacosDetalle;

    @Column(columnDefinition = "TEXT")
    private String indicaciones;

    @Column(nullable = false, length = 30)
    private String estado; // PENDIENTE, PREPARADO, ENTREGADO

    private LocalDateTime fechaEmision;
    private LocalDateTime fechaEntrega;
    private String despachadoPor;

    @PrePersist
    public void prePersist() {
        if (this.fechaEmision == null) {
            this.fechaEmision = LocalDateTime.now();
        }
        if (this.estado == null) {
            this.estado = "PENDIENTE";
        }
    }
}
