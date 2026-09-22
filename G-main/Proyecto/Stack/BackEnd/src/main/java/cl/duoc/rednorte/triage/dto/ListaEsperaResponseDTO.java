package cl.duoc.rednorte.triage.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ListaEsperaResponseDTO {

    private Long idListaEspera;
    private Long idPaciente;
    private String rutPaciente;
    private String nombrePaciente;
    private String emailPaciente;
    private String prevision;
    private String sexoBiologico;
    private String grupoSanguineo;
    private List<String> alergias;
    private List<String> enfermedadesCronicas;

    private String especialidad;
    private String nivelUrgencia;
    private String escalaTriage;
    private String presionArterial;
    private Integer frecuenciaCardiaca;
    private Double temperatura;
    private Integer saturacionOxigeno;
    private String enfermeraResponsable;

    private String estado;
    private String motivoConsulta;
    private String diagnostico;
    private String observaciones;
    private String medicoTratante;

    private LocalDateTime fechaIngreso;
    private LocalDateTime fechaAtencion;
    private LocalDateTime fechaAlta;
    private Long minutosEnEspera;
}
