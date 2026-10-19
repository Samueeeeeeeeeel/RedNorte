package cl.duoc.rednorte.farmacia.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "inventario_farmacia")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventarioFarmacia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long idMedicamento;

    @Column(nullable = false, unique = true, length = 50)
    private String codigo;

    @Column(nullable = false, length = 150)
    private String principioActivo;

    @Column(length = 100)
    private String presentacion;

    @Column(length = 100)
    private String concentracion;

    @Column(nullable = false)
    private Integer stockActual;

    @Column(nullable = false)
    private Integer stockMinimo;

    @Column(length = 100)
    private String ubicacionBodega;

    private LocalDateTime ultimaActualizacion;

    @PrePersist
    @PreUpdate
    public void preUpdate() {
        this.ultimaActualizacion = LocalDateTime.now();
    }
}
