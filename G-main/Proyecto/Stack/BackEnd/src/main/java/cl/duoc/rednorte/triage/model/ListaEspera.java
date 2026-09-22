package cl.duoc.rednorte.triage.model;

import cl.duoc.rednorte.paciente.model.Paciente;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "listas_espera")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ListaEspera {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_lista_espera")
    private Long idListaEspera;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "id_paciente", nullable = false)
    private Paciente paciente;

    @Column(nullable = false, length = 100)
    private String especialidad;

    // Nivel de urgencia: ALTA (C1/C2 - Emergencia/Urgencia), MEDIA (C3), BAJA (C4)
    @Column(name = "nivel_urgencia", nullable = false, length = 20)
    private String nivelUrgencia;

    // Estado: PENDIENTE, EN_ATENCION, ATENDIDO, CANCELADO
    @Column(nullable = false, length = 20)
    private String estado;

    @Column(name = "motivo_consulta", length = 500)
    private String motivoConsulta;

    @Column(name = "diagnostico", length = 1000)
    private String diagnostico;

    @Column(name = "observaciones", length = 1000)
    private String observaciones;

    @Column(name = "escala_triage", length = 10)
    private String escalaTriage;

    @Column(name = "presion_arterial", length = 20)
    private String presionArterial;

    @Column(name = "frecuencia_cardiaca")
    private Integer frecuenciaCardiaca;

    @Column(name = "temperatura")
    private Double temperatura;

    @Column(name = "saturacion_oxigeno")
    private Integer saturacionOxigeno;

    @Column(name = "enfermera_responsable", length = 150)
    private String enfermeraResponsable;

    @Column(name = "medico_tratante", length = 150)
    private String medicoTratante;

    @Column(name = "fecha_ingreso", nullable = false)
    private LocalDateTime fechaIngreso;

    @Column(name = "fecha_atencion")
    private LocalDateTime fechaAtencion;

    @Column(name = "fecha_alta")
    private LocalDateTime fechaAlta;

    @PrePersist
    public void prePersist() {
        if (this.fechaIngreso == null) {
            this.fechaIngreso = LocalDateTime.now();
        }
        if (this.estado == null) {
            this.estado = "PENDIENTE";
        }
    }
}
