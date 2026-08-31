package cl.duoc.rednorte.datos_clinicos.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DatosClinicos {
    private String grupoSanguineo;
    @Builder.Default
    private Boolean niegaAlergias = false;
    @Builder.Default
    private List<String> alergias = new ArrayList<>();
    @Builder.Default
    private List<String> enfermedadesCronicas = new ArrayList<>();
    @Builder.Default
    private List<FarmacoHabitual> farmacosHabituales = new ArrayList<>();
    @Builder.Default
    private List<String> sintomasGuia = new ArrayList<>();
    private String relatoAnamnesis;
    private Double pesoKg;
    private Double alturaCm;
}