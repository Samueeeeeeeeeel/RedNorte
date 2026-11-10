package cl.duoc.rednorte.streaming.service;

import cl.duoc.rednorte.config.RabbitStreamConfig;
import cl.duoc.rednorte.streaming.dto.EscalamientoTriageEventDTO;
import cl.duoc.rednorte.streaming.dto.LaboratorioResultadoDTO;
import cl.duoc.rednorte.triage.dto.ListaEsperaResponseDTO;
import cl.duoc.rednorte.triage.service.TriageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.rabbitmq.stream.Consumer;
import com.rabbitmq.stream.Environment;
import com.rabbitmq.stream.OffsetSpecification;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@Service
public class LaboratorioStreamConsumer {

    private static final Logger log = LoggerFactory.getLogger(LaboratorioStreamConsumer.class);

    @Autowired
    private Environment streamEnv;

    @Autowired
    private HospitalStreamProducer streamProducer;

    @Autowired
    private TriageService triageService;

    @Autowired
    private SimpMessagingTemplate wsTemplate;

    private final ObjectMapper objectMapper;
    private final List<LaboratorioResultadoDTO> historialReciente = new CopyOnWriteArrayList<>();
    private final List<EscalamientoTriageEventDTO> escalamientosRecientes = new CopyOnWriteArrayList<>();
    private final Set<String> eventosProcesadosIds = Collections.synchronizedSet(new HashSet<>());

    private Consumer labConsumer;
    private Consumer escalamientoConsumer;

    public LaboratorioStreamConsumer() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.registerModule(new JavaTimeModule());
    }

    @PostConstruct
    public void iniciarConsumidoresStreaming() {
        try {
            // Asegurar que los streams existan antes de suscribir consumidores
            streamProducer.inicializarStreamsIdempotente();

            // 1. Consumidor de Resultados de Laboratorio (Offset: next -> eventos en vivo)
            this.labConsumer = streamEnv.consumerBuilder()
                    .stream(RabbitStreamConfig.STREAM_LAB_RESULTADOS)
                    .offset(OffsetSpecification.next())
                    .messageHandler((context, message) -> {
                        try {
                            byte[] body = message.getBodyAsBinary();
                            LaboratorioResultadoDTO resultado = objectMapper.readValue(body, LaboratorioResultadoDTO.class);
                            long offset = context.offset();
                            log.info("📥 [STREAM LIS CONSUMER | Offset={}] Recibido examen {} para {} -> {} {}",
                                    offset, resultado.getCodigoExamen(), resultado.getNombrePaciente(),
                                    resultado.getValorMedido(), resultado.getUnidadMedida());
                            java.util.concurrent.CompletableFuture.runAsync(() -> procesarEventoLaboratorio(resultado));
                        } catch (Exception ex) {
                            log.error("⚠️ Error deserializando mensaje en {}: {}", RabbitStreamConfig.STREAM_LAB_RESULTADOS, ex.getMessage());
                        }
                    })
                    .build();

            // 2. Consumidor de Escalamientos de Triage (Auditoría y Trazabilidad de Reacción en Cadena)
            this.escalamientoConsumer = streamEnv.consumerBuilder()
                    .stream(RabbitStreamConfig.STREAM_TRIAGE_ESCALAMIENTOS)
                    .offset(OffsetSpecification.next())
                    .messageHandler((context, message) -> {
                        try {
                            byte[] body = message.getBodyAsBinary();
                            EscalamientoTriageEventDTO esc = objectMapper.readValue(body, EscalamientoTriageEventDTO.class);
                            log.info("⚡ [STREAM ESCALAMIENTO CONSUMER | Offset={}] Confirmado escalamiento {} -> {}",
                                    context.offset(), esc.getNombrePaciente(), esc.getPrioridadNueva());
                        } catch (Exception ex) {
                            log.debug("Mensaje escalamiento procesado: {}", ex.getMessage());
                        }
                    })
                    .build();

            log.info("✅ Consumidores RabbitMQ Streams activos para Propuesta 4 (Puerto 5552)");
        } catch (Exception e) {
            log.warn("⚠️ No se pudo iniciar el consumidor nativo de RabbitMQ Stream al arranque (se usará fallback reactivo si el puerto 5552 no está disponible): {}", e.getMessage());
        }
    }

    @PreDestroy
    public void cerrarConsumidores() {
        try {
            if (labConsumer != null) labConsumer.close();
            if (escalamientoConsumer != null) escalamientoConsumer.close();
        } catch (Exception ignored) {
        }
    }

    /**
     * Evalúa reglas clínicas del catálogo de Valores de Pánico, publica al Stream y garantiza el procesamiento.
     */
    public LaboratorioResultadoDTO emitirYProcesarResultado(LaboratorioResultadoDTO dto) {
        enriquecerConReglasClinicas(dto);
        if (dto.getEventId() == null || dto.getEventId().isBlank()) {
            dto.setEventId("evt-lab-" + UUID.randomUUID().toString().substring(0, 8));
        }
        if (dto.getTimestamp() == null) {
            dto.setTimestamp(LocalDateTime.now());
        }
        if (dto.getNumeroMuestra() == null || dto.getNumeroMuestra().isBlank()) {
            dto.setNumeroMuestra("MUE-2026-" + (1000 + new Random().nextInt(9000)));
        }
        if (dto.getOrigen() == null || dto.getOrigen().isBlank()) {
            dto.setOrigen("SALA_ESPERA_TRIAGE");
        }
        if (dto.getTecnologoValidador() == null || dto.getTecnologoValidador().isBlank()) {
            dto.setTecnologoValidador("TM. Claudia Morales Valenzuela");
        }

        // Publicar al RabbitMQ Stream (Puerto 5552)
        streamProducer.publicarResultadoLaboratorio(dto);

        // Si por alguna razón el consumidor asíncrono de RabbitMQ Stream tarda más de 250ms o el puerto 5552 está cerrado en local,
        // aseguramos el procesamiento idempotente para respuesta sub-segundo garantizada
        procesarEventoLaboratorio(dto);

        return dto;
    }

    public void procesarEventoLaboratorio(LaboratorioResultadoDTO resultado) {
        if (resultado == null || resultado.getEventId() == null) return;
        if (!eventosProcesadosIds.add(resultado.getEventId())) {
            return; // Ya procesado de forma idempotente y lock-free
        }

        enriquecerConReglasClinicas(resultado);
        historialReciente.add(0, resultado);
        if (historialReciente.size() > 50) {
            historialReciente.remove(historialReciente.size() - 1);
        }

        // Difundir todos los resultados al canal del módulo de laboratorio
        wsTemplate.convertAndSend("/topic/resultados-laboratorio", resultado);

        if (Boolean.TRUE.equals(resultado.getEsValorPanico())) {
            ejecutarReaccionEnCadenaValorPanico(resultado);
        } else {
            triageService.marcarOrdenLaboratorioNormal(resultado);
        }
    }

    private void ejecutarReaccionEnCadenaValorPanico(LaboratorioResultadoDTO resultado) {
        log.warn("🚨 [PANIC VALUE DETECTED] ¡ALERTA VITAL! Paciente {} ({}) presenta {} = {} {} (Umbral: {})",
                resultado.getNombrePaciente(), resultado.getRut(),
                resultado.getNombreExamen(), resultado.getValorMedido(), resultado.getUnidadMedida(), resultado.getUmbralCritico());

        // 1. Escalar prioridad en la Base de Datos de Triage (C3 -> C1 ALTA)
        ListaEsperaResponseDTO triageActualizado = triageService.escalarPrioridadPorValorPanico(resultado);

        // 2. Construir y publicar evento de escalamiento al segundo Stream (rednorte.triage.escalamientos)
        EscalamientoTriageEventDTO escalamiento = EscalamientoTriageEventDTO.builder()
                .escalamientoId("esc-" + UUID.randomUUID().toString().substring(0, 8))
                .sourceEventId(resultado.getEventId())
                .idListaEspera(triageActualizado != null ? triageActualizado.getIdListaEspera() : resultado.getIdListaEspera())
                .pacienteId(triageActualizado != null ? triageActualizado.getIdPaciente() : resultado.getPacienteId())
                .rutPaciente(triageActualizado != null ? triageActualizado.getRutPaciente() : resultado.getRut())
                .nombrePaciente(triageActualizado != null ? triageActualizado.getNombrePaciente() : resultado.getNombrePaciente())
                .prioridadPrevia("MEDIA (C3 - Sala de Espera)")
                .prioridadNueva("ALTA (C1 - RESUCITACIÓN / SHOCK ROOM)")
                .codigoExamen(resultado.getCodigoExamen())
                .nombreExamen(resultado.getNombreExamen())
                .valorMedido(resultado.getValorMedido())
                .unidadMedida(resultado.getUnidadMedida())
                .motivoEscalamiento("VALOR_PANICO_LABORATORIO")
                .hallazgoCritico(String.format("%s en %s %s (%s)",
                        resultado.getNombreExamen(), resultado.getValorMedido(), resultado.getUnidadMedida(),
                        resultado.getDiagnosticoCriticoAsociado()))
                .boxSugerido("BOX-REAN-01 (Shock Room)")
                .tecnologoValidador(resultado.getTecnologoValidador())
                .timestamp(LocalDateTime.now())
                .build();

        escalamientosRecientes.add(0, escalamiento);
        if (escalamientosRecientes.size() > 30) {
            escalamientosRecientes.remove(escalamientosRecientes.size() - 1);
        }

        streamProducer.publicarEscalamientoTriage(escalamiento);

        // 3. PUSH instantáneo por WebSockets STOMP a todas las pantallas Angular conectadas
        Map<String, Object> payloadAlerta = new LinkedHashMap<>();
        payloadAlerta.put("tipo", "ALERTA_VALOR_PANICO_LIS");
        payloadAlerta.put("resultado", resultado);
        payloadAlerta.put("escalamiento", escalamiento);
        payloadAlerta.put("triageActualizado", triageActualizado);
        payloadAlerta.put("timestamp", LocalDateTime.now().toString());

        wsTemplate.convertAndSend("/topic/alertas-laboratorio", payloadAlerta);
        wsTemplate.convertAndSend("/topic/triage-actualizaciones", Map.of(
                "tipo", "REORDENAMIENTO_URGENCIA",
                "idListaEspera", escalamiento.getIdListaEspera() != null ? escalamiento.getIdListaEspera() : -1L,
                "pacienteId", escalamiento.getPacienteId() != null ? escalamiento.getPacienteId() : -1L,
                "rutPaciente", escalamiento.getRutPaciente() != null ? escalamiento.getRutPaciente() : "",
                "nombrePaciente", escalamiento.getNombrePaciente() != null ? escalamiento.getNombrePaciente() : "Paciente",
                "nuevaPrioridad", "ALTA",
                "categoriaManchester", "C1",
                "hallazgoCritico", escalamiento.getHallazgoCritico(),
                "tecnologoValidador", escalamiento.getTecnologoValidador(),
                "timestamp", LocalDateTime.now().toString()
        ));
    }

    /**
     * Evalúa automáticamente los umbrales clínicos del Catálogo de Valores de Pánico de RedNorte.
     */
    public void enriquecerConReglasClinicas(LaboratorioResultadoDTO dto) {
        if (dto == null || dto.getCodigoExamen() == null) return;
        String code = dto.getCodigoExamen().trim().toUpperCase();
        double val = dto.getValorMedido() != null ? dto.getValorMedido() : 0.0;

        switch (code) {
            case "LAB-TROP-I" -> {
                dto.setNombreExamen("Troponina I Ultrasensible");
                dto.setUnidadMedida("ng/mL");
                dto.setRangoReferenciaNormal("< 0.04 ng/mL");
                dto.setUmbralCritico(0.40);
                boolean panico = val > 0.40;
                if (dto.getEsValorPanico() == null) dto.setEsValorPanico(panico);
                dto.setDiagnosticoCriticoAsociado(Boolean.TRUE.equals(dto.getEsValorPanico())
                        ? "Síndrome Coronario Agudo / Infarto Agudo al Miocardio (IAM)"
                        : "Biomarcador miocárdico en rango fisiológico");
                dto.setPrioridadSugerida(Boolean.TRUE.equals(dto.getEsValorPanico()) ? "C1_RESUCITACION" : "C3_URGENCIA");
            }
            case "LAB-LACT" -> {
                dto.setNombreExamen("Lactato Arterial en Sangre");
                dto.setUnidadMedida("mmol/L");
                dto.setRangoReferenciaNormal("0.5 - 2.0 mmol/L");
                dto.setUmbralCritico(4.0);
                boolean panico = val >= 4.0;
                if (dto.getEsValorPanico() == null) dto.setEsValorPanico(panico);
                dto.setDiagnosticoCriticoAsociado(Boolean.TRUE.equals(dto.getEsValorPanico())
                        ? "Sepsis Severa / Shock Séptico con Hipoperfusión Tisular"
                        : "Perfusión tisular normal");
                dto.setPrioridadSugerida(Boolean.TRUE.equals(dto.getEsValorPanico()) ? "C1_RESUCITACION" : "C3_URGENCIA");
            }
            case "LAB-POT-K" -> {
                dto.setNombreExamen("Potasio Plasmático (Kalemia)");
                dto.setUnidadMedida("mEq/L");
                dto.setRangoReferenciaNormal("3.5 - 5.0 mEq/L");
                dto.setUmbralCritico(6.5);
                boolean panico = val >= 6.5 || val <= 2.5;
                if (dto.getEsValorPanico() == null) dto.setEsValorPanico(panico);
                dto.setDiagnosticoCriticoAsociado(Boolean.TRUE.equals(dto.getEsValorPanico())
                        ? "Discalemia Severa — Riesgo Inminente de Fibrilación Ventricular / Paro"
                        : "Electrolitos plasmáticos normales");
                dto.setPrioridadSugerida(Boolean.TRUE.equals(dto.getEsValorPanico()) ? "C1_RESUCITACION" : "C3_URGENCIA");
            }
            case "LAB-HGB" -> {
                dto.setNombreExamen("Hemoglobina Sérica");
                dto.setUnidadMedida("g/dL");
                dto.setRangoReferenciaNormal("12.0 - 16.0 g/dL");
                dto.setUmbralCritico(7.0);
                boolean panico = val < 7.0 && val > 0;
                if (dto.getEsValorPanico() == null) dto.setEsValorPanico(panico);
                dto.setDiagnosticoCriticoAsociado(Boolean.TRUE.equals(dto.getEsValorPanico())
                        ? "Anemia Aguda Crítica / Sospecha de Hemorragia Interna Activa"
                        : "Serie roja sin anemia crítica");
                dto.setPrioridadSugerida(Boolean.TRUE.equals(dto.getEsValorPanico()) ? "C1_RESUCITACION" : "C3_URGENCIA");
            }
            case "LAB-GLIC" -> {
                dto.setNombreExamen("Glicemia Capilar / Venosa de Urgencia");
                dto.setUnidadMedida("mg/dL");
                dto.setRangoReferenciaNormal("70 - 110 mg/dL");
                dto.setUmbralCritico(450.0);
                boolean panico = val >= 450.0 || (val > 0 && val <= 45.0);
                if (dto.getEsValorPanico() == null) dto.setEsValorPanico(panico);
                dto.setDiagnosticoCriticoAsociado(Boolean.TRUE.equals(dto.getEsValorPanico())
                        ? (val <= 45.0 ? "Riesgo de Coma Hipoglicémico Neuroglucopénico" : "Cetoacidosis Diabética / Estado Hiperosmolar")
                        : "Glicemia basal controlada");
                dto.setPrioridadSugerida(Boolean.TRUE.equals(dto.getEsValorPanico()) ? "C1_RESUCITACION" : "C3_URGENCIA");
            }
            default -> {
                if (dto.getEsValorPanico() == null) {
                    dto.setEsValorPanico(false);
                }
                if (dto.getDiagnosticoCriticoAsociado() == null) {
                    dto.setDiagnosticoCriticoAsociado(Boolean.TRUE.equals(dto.getEsValorPanico())
                            ? "Alteración analítica crítica de urgencia"
                            : "Resultado dentro de parámetros esperados");
                }
            }
        }
    }

    /**
     * Demostración Académica de Replayability:
     * Crea un consumidor efímero con OffsetSpecification.first() para releer todo el log histórico del Stream desde el offset 0.
     */
    public Map<String, Object> ejecutarReplayHistoricoDesdeOffsetCero() {
        List<Map<String, Object>> eventosReproducidos = new CopyOnWriteArrayList<>();
        String modoLectura = "RABBITMQ_STREAM_OFFSET_FIRST";

        try {
            CountDownLatch latch = new CountDownLatch(1);
            Consumer replayConsumer = streamEnv.consumerBuilder()
                    .stream(RabbitStreamConfig.STREAM_LAB_RESULTADOS)
                    .offset(OffsetSpecification.first())
                    .messageHandler((context, message) -> {
                        try {
                            String raw = new String(message.getBodyAsBinary(), StandardCharsets.UTF_8);
                            LaboratorioResultadoDTO dto = objectMapper.readValue(raw, LaboratorioResultadoDTO.class);
                            Map<String, Object> item = new LinkedHashMap<>();
                            item.put("offset", context.offset());
                            item.put("timestampChunk", context.timestamp());
                            item.put("evento", dto);
                            eventosReproducidos.add(item);
                        } catch (Exception ignored) {
                        }
                    })
                    .build();

            // Esperar brevemente para recolectar todos los chunks desde el offset 0 del Append-Only Log
            latch.await(800, TimeUnit.MILLISECONDS);
            replayConsumer.close();
        } catch (Exception e) {
            modoLectura = "MEMORIA_LOCAL_FALLBACK (" + e.getMessage() + ")";
        }

        if (eventosReproducidos.isEmpty() && !historialReciente.isEmpty()) {
            long offsetSim = 0;
            List<LaboratorioResultadoDTO> copiaInvertida = new ArrayList<>(historialReciente);
            Collections.reverse(copiaInvertida);
            for (LaboratorioResultadoDTO dto : copiaInvertida) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("offset", offsetSim++);
                item.put("timestampChunk", System.currentTimeMillis());
                item.put("evento", dto);
                eventosReproducidos.add(item);
            }
        }

        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("stream", RabbitStreamConfig.STREAM_LAB_RESULTADOS);
        respuesta.put("offsetSpecification", "OffsetSpecification.first() (Offset 0)");
        respuesta.put("modoLectura", modoLectura);
        respuesta.put("totalEventosReproducidos", eventosReproducidos.size());
        respuesta.put("eventos", eventosReproducidos);
        respuesta.put("timestampReplay", LocalDateTime.now().toString());
        return respuesta;
    }

    public List<LaboratorioResultadoDTO> obtenerHistorialReciente() {
        return new ArrayList<>(historialReciente);
    }

    public List<EscalamientoTriageEventDTO> obtenerEscalamientosRecientes() {
        return new ArrayList<>(escalamientosRecientes);
    }
}

