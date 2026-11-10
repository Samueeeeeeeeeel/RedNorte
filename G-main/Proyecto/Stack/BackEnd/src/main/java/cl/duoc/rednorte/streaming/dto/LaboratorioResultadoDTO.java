package cl.duoc.rednorte.streaming.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LaboratorioResultadoDTO {
    private String eventId;
    private Long idListaEspera;
    private Long pacienteId;
    @JsonAlias({"rutPaciente"})
    private String rut;
    private String nombrePaciente;
    private String numeroMuestra;
    @JsonAlias({"tipoExamen"})
    private String codigoExamen;              // ej: "LAB-TROP-I", "LAB-LACT", "LAB-HGB", "LAB-POT-K", "LAB-GLIC"
    private String nombreExamen;              // ej: "Troponina I Ultrasensible"
    @JsonAlias({"valorNumerico"})
    private Double valorMedido;               // ej: 1.45
    @JsonAlias({"unidad"})
    private String unidadMedida;              // ej: "ng/mL"
    @JsonAlias({"rangoReferencia"})
    private String rangoReferenciaNormal;     // ej: "< 0.04 ng/mL"
    private Double umbralCritico;             // ej: 0.40
    private Boolean esValorPanico;            // true si supera umbral vital
    @JsonAlias({"observacionClinica"})
    private String diagnosticoCriticoAsociado;// ej: "Síndrome Coronario Agudo (Infarto Agudo al Miocardio)"
    private String prioridadSugerida;         // ej: "C1_RESUCITACION"
    private String origen;                    // ej: "SALA_ESPERA_TRIAGE"
    private String tecnologoValidador;        // ej: "TM. Claudia Morales Valenzuela"
    private LocalDateTime timestamp;
}

