package cl.duoc.rednorte.streaming.controller;

import cl.duoc.rednorte.auth_service.model.Usuario;
import cl.duoc.rednorte.config.RabbitStreamConfig;
import cl.duoc.rednorte.paciente.model.Paciente;
import cl.duoc.rednorte.paciente.repository.PacienteRepository;
import cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO;
import cl.duoc.rednorte.streaming.dto.LaboratorioResultadoDTO;
import cl.duoc.rednorte.streaming.dto.MetricasSaturacionDTO;
import cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario;
import cl.duoc.rednorte.streaming.service.HospitalMetricsAggregatorService;
import cl.duoc.rednorte.streaming.service.HospitalStreamProducer;
import cl.duoc.rednorte.streaming.service.LaboratorioStreamConsumer;
import cl.duoc.rednorte.triage.model.ListaEspera;
import cl.duoc.rednorte.triage.repository.ListaEsperaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/api")
public class LaboratorioStreamingController {

    @Autowired
    private LaboratorioStreamConsumer laboratorioStreamConsumer;

    @Autowired
    private HospitalMetricsAggregatorService metricsAggregatorService;

    @Autowired
    private HospitalStreamProducer hospitalStreamProducer;

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private ListaEsperaRepository listaEsperaRepository;

    @Autowired
    private cl.duoc.rednorte.service.FirebaseEventPublisher firebaseEventPublisher;

    /**
     * Propuesta 4: Emite un resultado clínico de Laboratorio al Stream rednorte.laboratorio.resultados (Puerto 5552)
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_LABORATORIO', 'ADMIN', 'LABORATORIO', 'Administrador', 'Laboratorio')")
    @PostMapping({"/laboratorio/emitir-resultado", "/laboratorio/simular"})
    public ResponseEntity<Map<String, Object>> emitirResultadoLaboratorio(@RequestBody LaboratorioResultadoDTO dto) {
        LaboratorioResultadoDTO procesado = laboratorioStreamConsumer.emitirYProcesarResultado(dto);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "TRANSMITIDO_AL_STREAM");
        resp.put("streamDestino", RabbitStreamConfig.STREAM_LAB_RESULTADOS);
        resp.put("protocolo", "RabbitMQ Stream Binary Protocol (Puerto 5552)");
        resp.put("esValorPanico", procesado.getEsValorPanico());
        resp.put("accionGatillada", Boolean.TRUE.equals(procesado.getEsValorPanico())
                ? "ESCALAMIENTO_AUTOMATICO_C1_Y_ALERTA_WEBSOCKET"
                : "REGISTRO_HISTORIAL_SIN_ESCALAMIENTO");
        resp.put("resultado", procesado);
        return ResponseEntity.ok(resp);
    }

    /**
     * Propuesta 4: Catálogo oficial de Exámenes de Urgencia y Umbrales de Pánico Clínico
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ROLE_LABORATORIO', 'ADMIN', 'MEDICO', 'ENFERMERA', 'LABORATORIO', 'Administrador', 'Médico', 'Enfermera', 'Laboratorio')")
    @GetMapping("/laboratorio/catalogo-examenes")
    public ResponseEntity<List<Map<String, Object>>> obtenerCatalogoExamenes() {
        List<Map<String, Object>> catalogo = List.of(
                Map.of(
                        "codigoExamen", "LAB-TROP-I",
                        "nombreExamen", "Troponina I Ultrasensible",
                        "unidadMedida", "ng/mL",
                        "rangoNormal", "< 0.04 ng/mL",
                        "umbralCritico", 0.40,
                        "presetNormal", 0.02,
                        "presetPanico", 1.45,
                        "diagnosticoCritico", "Síndrome Coronario Agudo (Infarto Miocárdico)"
                ),
                Map.of(
                        "codigoExamen", "LAB-LACT",
                        "nombreExamen", "Lactato Arterial en Sangre",
                        "unidadMedida", "mmol/L",
                        "rangoNormal", "0.5 - 2.0 mmol/L",
                        "umbralCritico", 4.0,
                        "presetNormal", 1.2,
                        "presetPanico", 5.8,
                        "diagnosticoCritico", "Sepsis Grave / Shock Séptico"
                ),
                Map.of(
                        "codigoExamen", "LAB-POT-K",
                        "nombreExamen", "Potasio Plasmático (Kalemia)",
                        "unidadMedida", "mEq/L",
                        "rangoNormal", "3.5 - 5.0 mEq/L",
                        "umbralCritico", 6.5,
                        "presetNormal", 4.2,
                        "presetPanico", 7.1,
                        "diagnosticoCritico", "Riesgo Inminente de Paro Cardiorrespiratorio"
                ),
                Map.of(
                        "codigoExamen", "LAB-HGB",
                        "nombreExamen", "Hemoglobina Sérica",
                        "unidadMedida", "g/dL",
                        "rangoNormal", "12.0 - 16.0 g/dL",
                        "umbralCritico", 7.0,
                        "presetNormal", 13.8,
                        "presetPanico", 5.4,
                        "diagnosticoCritico", "Anemia Severa / Hemorragia Interna Activa"
                ),
                Map.of(
                        "codigoExamen", "LAB-GLIC",
                        "nombreExamen", "Glicemia Venosa de Urgencia",
                        "unidadMedida", "mg/dL",
                        "rangoNormal", "70 - 110 mg/dL",
                        "umbralCritico", 450.0,
                        "presetNormal", 94.0,
                        "presetPanico", 520.0,
                        "diagnosticoCritico", "Cetoacidosis Diabética / Coma Hiperosmolar"
                )
        );
        return ResponseEntity.ok(catalogo);
    }

    /**
     * Propuesta 4: Obtiene los últimos eventos procesados en los streams de Laboratorio y Escalamientos
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ROLE_LABORATORIO', 'ADMIN', 'MEDICO', 'ENFERMERA', 'LABORATORIO', 'Administrador', 'Médico', 'Enfermera', 'Laboratorio')")
    @GetMapping("/laboratorio/historial")
    public ResponseEntity<Map<String, Object>> obtenerHistorialStream() {
        return ResponseEntity.ok(Map.of(
                "streamResultados", RabbitStreamConfig.STREAM_LAB_RESULTADOS,
                "streamEscalamientos", RabbitStreamConfig.STREAM_TRIAGE_ESCALAMIENTOS,
                "resultados", laboratorioStreamConsumer.obtenerHistorialReciente(),
                "escalamientos", laboratorioStreamConsumer.obtenerEscalamientosRecientes()
        ));
    }

    /**
     * Propuesta 4: Demostración de Replayability (Relectura histórica desde OffsetSpecification.first())
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador')")
    @PostMapping("/laboratorio/replay")
    public ResponseEntity<Map<String, Object>> ejecutarReplayDesdeOffsetCero() {
        return ResponseEntity.ok(laboratorioStreamConsumer.ejecutarReplayHistoricoDesdeOffsetCero());
    }

    /**
     * Propuesta 3: Snapshot en memoria del Dashboard Operativo de Saturación
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ROLE_ADMISION', 'ROLE_LABORATORIO', 'ADMIN', 'MEDICO', 'ENFERMERA', 'ADMISION', 'LABORATORIO', 'Administrador', 'Médico', 'Enfermera', 'Admisión', 'Laboratorio')")
    @GetMapping("/streaming/saturacion/snapshot")
    public ResponseEntity<MetricasSaturacionDTO> obtenerSnapshotSaturacion() {
        return ResponseEntity.ok(metricsAggregatorService.calcularSnapshotEnMemoria());
    }

    /**
     * Adscribe o libera a un médico de guardia en un Box físico de atención.
     * En caso de que el box ya esté ocupado por otro médico, responde con HTTP 409 Conflict.
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ADMIN', 'MEDICO', 'ENFERMERA', 'Administrador', 'Médico', 'Enfermera')")
    @PostMapping("/streaming/saturacion/medico-box")
    public ResponseEntity<?> gestionarMedicoBox(@RequestBody Map<String, String> body) {
        String accion = body.getOrDefault("accion", "ASIGNAR");
        String boxId = body.get("boxId");
        String nombre = body.getOrDefault("nombreMedico", "Médico de Guardia");
        String rut = body.getOrDefault("rutMedico", "");
        String especialidad = body.getOrDefault("especialidad", "Medicina General");

        try {
            MetricasSaturacionDTO snap;
            if ("LIBERAR".equalsIgnoreCase(accion)) {
                snap = metricsAggregatorService.desvincularMedicoDeBox(boxId, rut, nombre);
            } else {
                snap = metricsAggregatorService.adscribirMedicoABox(boxId, nombre, rut, especialidad);
            }

            Map<String, Object> resp = new LinkedHashMap<>();
            resp.put("boxId", boxId);
            resp.put("medicoAsignado", nombre);
            resp.put("snapshot", snap);
            return ResponseEntity.ok(resp);
        } catch (IllegalArgumentException ex) {
            log.warn("⚠️ Conflicto al adscribir médico a box {}: {}", boxId, ex.getMessage());
            return ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT).body(Map.of(
                    "error", "Box ocupado",
                    "mensaje", ex.getMessage()
            ));
        }
    }

    /**
     * Retorna el mapa actual de médicos en turno asignados a sus respectivos boxes.
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ROLE_ADMISION', 'ROLE_LABORATORIO', 'ADMIN', 'MEDICO', 'ENFERMERA', 'ADMISION', 'LABORATORIO', 'Administrador', 'Médico', 'Enfermera', 'Admisión', 'Laboratorio')")
    @GetMapping("/streaming/saturacion/medicos-turnos")
    public ResponseEntity<Map<String, HospitalMetricsAggregatorService.MedicoTurnoBoxDTO>> obtenerMedicosEnTurno() {
        return ResponseEntity.ok(metricsAggregatorService.obtenerMedicosEnTurno());
    }

    /**
     * Ocupa o libera un Box de Evaluación de Enfermería (BOX-TRIAGE-01 / BOX-TRIAGE-02)
     * cuando la enfermera inicia o cancela la evaluación clínica de un paciente.
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_ENFERMERA', 'ADMIN', 'ENFERMERA', 'Administrador', 'Enfermera')")
    @PostMapping("/streaming/saturacion/triage-enfermeria")
    public ResponseEntity<Map<String, Object>> gestionarBoxTriageEnfermeria(@RequestBody Map<String, String> body) {
        String accion = body.getOrDefault("accion", "INICIAR_EVALUACION");
        String rut = body.getOrDefault("rutPaciente", "");
        String nombre = body.getOrDefault("nombrePaciente", "Paciente");
        String profesional = body.getOrDefault("profesional", "Enfermera de Turno");

        String boxTriage = null;
        if ("INICIAR_EVALUACION".equalsIgnoreCase(accion)) {
            boxTriage = metricsAggregatorService.ocuparBoxTriageEnfermeria(rut, nombre, profesional);
        } else {
            metricsAggregatorService.liberarBoxTriageEnfermeria(rut, nombre);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("boxTriageAsignado", boxTriage);
        resp.put("snapshot", metricsAggregatorService.calcularSnapshotEnMemoria());
        return ResponseEntity.ok(resp);
    }

    /**
     * Propuesta 3: Operación en vivo sobre rednorte.eventos.hospitalarios usando EXCLUSIVAMENTE
     * pacientes registrados reales de la base de datos (sin usuarios ficticios).
     */
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador')")
    @PostMapping("/streaming/saturacion/simular-evento")
    public ResponseEntity<MetricasSaturacionDTO> simularEventoHospitalario(@RequestBody Map<String, Object> body) {
        String modo = String.valueOf(body.getOrDefault("modo", "ARRIBO_URGENCIA"));
        String boxIdSolicitado = body.get("boxId") != null ? String.valueOf(body.get("boxId")) : null;
        String rutSolicitado = body.get("rutPaciente") != null ? String.valueOf(body.get("rutPaciente")) : null;
        String nombreSolicitado = body.get("nombrePaciente") != null ? String.valueOf(body.get("nombrePaciente")) : null;

        String[] medicosTurno = {"Dr. Juan Pérez", "Dr. Roberto Silva", "Dra. María Paz Morales", "Dr. Fernando Castro"};
        Random rnd = new Random();

        List<ListaEspera> activos = listaEsperaRepository.findActivosOrdenadosPorPrioridad();
        Set<Long> idsPacientesActivos = activos.stream()
                .filter(l -> l.getPaciente() != null && l.getPaciente().getIdPaciente() != null)
                .map(l -> l.getPaciente().getIdPaciente())
                .collect(Collectors.toSet());

        List<Paciente> pacientesDisponibles = pacienteRepository.findAll().stream()
                .filter(p -> p.getUsuario() != null && Boolean.TRUE.equals(p.getUsuario().getEstado()))
                .filter(p -> !idsPacientesActivos.contains(p.getIdPaciente()))
                .collect(Collectors.toList());

        if ("LIBERAR_BOX".equalsIgnoreCase(modo)) {
            boolean liberadoEnBd = false;
            for (ListaEspera l : activos) {
                if (!"EN_ATENCION".equalsIgnoreCase(l.getEstado())) continue;
                Usuario u = l.getPaciente() != null ? l.getPaciente().getUsuario() : null;
                String rut = u != null && u.getRut() != null ? u.getRut() : "";
                String nombre = u != null && u.getNombre() != null ? u.getNombre() : "";

                boolean matchRut = rutSolicitado != null && !rutSolicitado.isBlank() && rut.equalsIgnoreCase(rutSolicitado.trim());
                boolean matchNombre = nombreSolicitado != null && !nombreSolicitado.isBlank() && nombre.equalsIgnoreCase(nombreSolicitado.trim());

                if (matchRut || matchNombre) {
                    l.setEstado("ATENDIDO");
                    l.setFechaAlta(LocalDateTime.now());
                    if (l.getDiagnostico() == null || l.getDiagnostico().isBlank()) {
                        l.setDiagnostico("Alta clínica emitida desde Monitor de Boxes");
                    }
                    listaEsperaRepository.save(l);
                    liberadoEnBd = true;

                    String obs = l.getObservaciones() != null ? l.getObservaciones() : "";
                    String cat = obs.contains("C1") ? "C1" : ("ALTA".equalsIgnoreCase(l.getNivelUrgencia()) ? "C2" : "C3");
                    hospitalStreamProducer.publicarEventoHospitalario(EventoHospitalarioDTO.builder()
                            .tipoEvento(TipoEventoHospitalario.PACIENTE_ALTA)
                            .idListaEspera(l.getIdListaEspera())
                            .pacienteId(l.getPaciente().getIdPaciente())
                            .rut(rut)
                            .nombrePaciente(nombre)
                            .boxId(boxIdSolicitado)
                            .categoriaTriage(cat)
                            .nivelUrgencia(l.getNivelUrgencia())
                            .profesionalResponsable(l.getMedicoTratante() != null ? l.getMedicoTratante() : "Médico de Turno")
                            .detalle("Box " + (boxIdSolicitado != null ? boxIdSolicitado : "") + " liberado — Alta registrada")
                            .timestamp(LocalDateTime.now())
                            .build());
                }
            }
            if (!liberadoEnBd) {
                metricsAggregatorService.liberarBoxEnMemoria(boxIdSolicitado, nombreSolicitado, rutSolicitado);
            }
            firebaseEventPublisher.publishTriageUpdate();
        } else if ("LIBERAR_CAMAS".equalsIgnoreCase(modo)) {
            List<ListaEspera> enAtencion = activos.stream()
                    .filter(l -> "EN_ATENCION".equalsIgnoreCase(l.getEstado()))
                    .collect(Collectors.toList());

            for (ListaEspera l : enAtencion) {
                Usuario u = l.getPaciente() != null ? l.getPaciente().getUsuario() : null;
                String rut = u != null && u.getRut() != null ? u.getRut() : "N/A";
                String nombre = u != null && u.getNombre() != null ? u.getNombre() : "Paciente";
                String obs = l.getObservaciones() != null ? l.getObservaciones() : "";
                String cat = obs.contains("C1") ? "C1" : ("ALTA".equalsIgnoreCase(l.getNivelUrgencia()) ? "C2" : "C3");
                String boxId = "C1".equals(cat) ? "BOX-REAN-01" : String.format("BOX-%02d", (l.getIdListaEspera() % 18) + 1);

                l.setEstado("ATENDIDO");
                l.setFechaAlta(LocalDateTime.now());
                if (l.getDiagnostico() == null || l.getDiagnostico().isBlank()) {
                    l.setDiagnostico("Alta médica ejecutada — Box liberado y sanitizado");
                }
                listaEsperaRepository.save(l);

                hospitalStreamProducer.publicarEventoHospitalario(EventoHospitalarioDTO.builder()
                        .tipoEvento(TipoEventoHospitalario.PACIENTE_ALTA)
                        .idListaEspera(l.getIdListaEspera())
                        .pacienteId(l.getPaciente() != null ? l.getPaciente().getIdPaciente() : null)
                        .rut(rut)
                        .nombrePaciente(nombre)
                        .boxId(boxId)
                        .categoriaTriage(cat)
                        .nivelUrgencia(l.getNivelUrgencia())
                        .profesionalResponsable(l.getMedicoTratante() != null ? l.getMedicoTratante() : "Médico de Turno")
                        .detalle("Alta médica ejecutada — Box " + boxId + " liberado")
                        .timestamp(LocalDateTime.now())
                        .build());
            }
            firebaseEventPublisher.publishTriageUpdate();
        } else if ("OLA_SATURACION".equalsIgnoreCase(modo)) {
            // 1. Pasar a EN_ATENCION a los pacientes registrados que estén esperando en Triage
            List<ListaEspera> enEspera = activos.stream()
                    .filter(l -> !"EN_ATENCION".equalsIgnoreCase(l.getEstado()))
                    .limit(3)
                    .collect(Collectors.toList());

            int idx = 0;
            for (ListaEspera l : enEspera) {
                Usuario u = l.getPaciente() != null ? l.getPaciente().getUsuario() : null;
                if (u == null) continue;
                String medico = medicosTurno[idx % medicosTurno.length];
                idx++;

                l.setEstado("EN_ATENCION");
                l.setFechaAtencion(LocalDateTime.now());
                if (l.getMedicoTratante() == null || l.getMedicoTratante().isBlank()) {
                    l.setMedicoTratante(medico);
                }
                ListaEspera guardado = listaEsperaRepository.save(l);

                String obs = guardado.getObservaciones() != null ? guardado.getObservaciones() : "";
                String cat = obs.contains("C1") ? "C1" : ("ALTA".equalsIgnoreCase(guardado.getNivelUrgencia()) ? "C2" : "C3");
                String boxId = "C1".equals(cat) ? "BOX-REAN-01" : String.format("BOX-%02d", (guardado.getIdListaEspera() % 18) + 1);

                hospitalStreamProducer.publicarEventoHospitalario(EventoHospitalarioDTO.builder()
                        .tipoEvento(TipoEventoHospitalario.BOX_ASIGNADO)
                        .idListaEspera(guardado.getIdListaEspera())
                        .pacienteId(guardado.getPaciente().getIdPaciente())
                        .rut(u.getRut())
                        .nombrePaciente(u.getNombre())
                        .boxId(boxId)
                        .categoriaTriage(cat)
                        .nivelUrgencia(guardado.getNivelUrgencia())
                        .tiempoEsperaMinutos(8.0 + (idx * 3.0))
                        .profesionalResponsable(guardado.getMedicoTratante())
                        .detalle("Paciente registrado asignado a " + boxId)
                        .timestamp(LocalDateTime.now())
                        .build());
            }

            // 2. Si aún faltan pacientes para la ola, ingresar hasta 2 pacientes registrados disponibles directamente a atención/espera
            int nuevos = Math.min(2, pacientesDisponibles.size());
            for (int i = 0; i < nuevos; i++) {
                Paciente p = pacientesDisponibles.get(i);
                Usuario u = p.getUsuario();
                String medico = medicosTurno[(idx + i) % medicosTurno.length];
                boolean directoABox = (enEspera.isEmpty() && i == 0);

                ListaEspera nuevo = ListaEspera.builder()
                        .paciente(p)
                        .especialidad("Medicina de Urgencia")
                        .nivelUrgencia(i % 2 == 0 ? "ALTA" : "MEDIA")
                        .estado(directoABox ? "EN_ATENCION" : "EN_EVALUACION")
                        .motivoConsulta("Consulta de Urgencia General")
                        .medicoTratante(medico)
                        .observaciones(i % 2 == 0 ? "[TRIAGE C2] Evaluación prioritaria" : "[TRIAGE C3] Urgencia mediana")
                        .fechaIngreso(LocalDateTime.now())
                        .fechaAtencion(directoABox ? LocalDateTime.now() : null)
                        .build();
                ListaEspera guardado = listaEsperaRepository.save(nuevo);
                String cat = "ALTA".equals(guardado.getNivelUrgencia()) ? "C2" : "C3";
                String boxId = String.format("BOX-%02d", (guardado.getIdListaEspera() % 18) + 1);

                hospitalStreamProducer.publicarEventoHospitalario(EventoHospitalarioDTO.builder()
                        .tipoEvento(directoABox ? TipoEventoHospitalario.BOX_ASIGNADO : TipoEventoHospitalario.PACIENTE_ARRIBO)
                        .idListaEspera(guardado.getIdListaEspera())
                        .pacienteId(p.getIdPaciente())
                        .rut(u.getRut())
                        .nombrePaciente(u.getNombre())
                        .boxId(directoABox ? boxId : null)
                        .categoriaTriage(cat)
                        .nivelUrgencia(guardado.getNivelUrgencia())
                        .tiempoEsperaMinutos(directoABox ? 5.0 : 0.0)
                        .profesionalResponsable(medico)
                        .detalle(directoABox ? ("Ingreso de paciente registrado a " + boxId) : "Ingreso de paciente registrado a Sala de Espera")
                        .timestamp(LocalDateTime.now())
                        .build());
            }
            firebaseEventPublisher.publishTriageUpdate();
        } else {
            // ARRIBO_URGENCIA: Ingresar 1 paciente registrado real que no esté activo en Lista de Espera
            if (!pacientesDisponibles.isEmpty()) {
                Paciente p = pacientesDisponibles.get(rnd.nextInt(pacientesDisponibles.size()));
                Usuario u = p.getUsuario();
                String medico = medicosTurno[rnd.nextInt(medicosTurno.length)];

                ListaEspera nuevo = ListaEspera.builder()
                        .paciente(p)
                        .especialidad("Medicina General")
                        .nivelUrgencia("MEDIA")
                        .estado("EN_EVALUACION")
                        .motivoConsulta("Consulta de Urgencia DAU")
                        .medicoTratante(medico)
                        .observaciones("[TRIAGE C3] Paciente registrado en Sala de Espera")
                        .fechaIngreso(LocalDateTime.now())
                        .build();
                ListaEspera guardado = listaEsperaRepository.save(nuevo);

                hospitalStreamProducer.publicarEventoHospitalario(EventoHospitalarioDTO.builder()
                        .tipoEvento(TipoEventoHospitalario.PACIENTE_ARRIBO)
                        .idListaEspera(guardado.getIdListaEspera())
                        .pacienteId(p.getIdPaciente())
                        .rut(u.getRut())
                        .nombrePaciente(u.getNombre())
                        .categoriaTriage("C3")
                        .nivelUrgencia("MEDIA")
                        .tiempoEsperaMinutos(0.0)
                        .profesionalResponsable("Admisión DAU")
                        .detalle("Ingreso de paciente registrado a Sala de Espera")
                        .timestamp(LocalDateTime.now())
                        .build());
                firebaseEventPublisher.publishTriageUpdate();
            }
        }

        return ResponseEntity.ok(metricsAggregatorService.calcularSnapshotEnMemoria());
    }
}
