package cl.duoc.rednorte.admin.service;

import cl.duoc.rednorte.admin.dto.CreateStreamRequestDTO;
import cl.duoc.rednorte.admin.dto.StreamDetailResponseDTO;
import cl.duoc.rednorte.admin.dto.UpdateStreamConfigRequestDTO;
import cl.duoc.rednorte.config.RabbitStreamConfig;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.stream.ByteCapacity;
import com.rabbitmq.stream.Environment;
import com.rabbitmq.stream.StreamStats;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Properties;

/**
 * Implementación del servicio administrador de RabbitMQ Streams.
 * Combina el protocolo binario nativo de Streams (puerto 5552) para creación, consulta de offsets y eliminación,
 * con la API de Management del clúster (puerto 15672) para listado global y actualización dinámica de retención.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StreamAdminServiceImpl implements StreamAdminService {

    private final Environment streamEnvironment;
    private final RabbitAdmin rabbitAdmin;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${spring.rabbitmq.host:localhost}")
    private String rabbitHost;

    @Value("${spring.rabbitmq.management.port:15672}")
    private int managementPort;

    @Value("${spring.rabbitmq.username:rednorte_admin}")
    private String rabbitUser;

    @Value("${spring.rabbitmq.password:}")
    private String rabbitPassword;

    @Override
    public List<Map<String, Object>> listStreams() {
        String url = String.format("http://%s:%d/api/queues/%%2F", rabbitHost, managementPort);
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Authorization", buildBasicAuthHeader())
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                List<Map<String, Object>> allQueues = objectMapper.readValue(
                        response.body(),
                        new TypeReference<List<Map<String, Object>>>() {}
                );
                List<Map<String, Object>> streams = new ArrayList<>();
                for (Map<String, Object> q : allQueues) {
                    if ("stream".equals(q.get("type"))) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("name", q.get("name"));
                        item.put("type", "stream");
                        item.put("messages", q.getOrDefault("messages", 0));
                        item.put("consumers", q.getOrDefault("consumers", 0));
                        item.put("node", q.getOrDefault("node", "rabbit@rabbitmq1"));
                        item.put("state", q.getOrDefault("state", "running"));
                        streams.add(item);
                    }
                }
                return streams;
            }
            log.warn("⚠️ [StreamAdminService] HTTP {} al consultar /api/queues/%2F, usando fallback local.", response.statusCode());
        } catch (Exception e) {
            log.warn("⚠️ [StreamAdminService] No se pudo consultar Management API para listar streams ({}), usando fallback.", e.getMessage());
        }

        List<String> coreStreams = List.of(
                RabbitStreamConfig.STREAM_LAB_RESULTADOS,
                RabbitStreamConfig.STREAM_TRIAGE_ESCALAMIENTOS,
                RabbitStreamConfig.STREAM_HOSPITAL_EVENTOS
        );
        List<Map<String, Object>> fallback = new ArrayList<>();
        for (String name : coreStreams) {
            boolean exists = false;
            try {
                exists = streamEnvironment.streamExists(name);
            } catch (Exception ignored) {
            }
            if (exists) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", name);
                item.put("type", "stream");
                item.put("state", "running");
                fallback.add(item);
            }
        }
        return fallback;
    }

    @Override
    public StreamDetailResponseDTO createStream(CreateStreamRequestDTO request) {
        String name = request.getName().trim();
        log.info("🌊 [StreamAdminService] Creando stream '{}' (maxBytes={}, maxAge={}s)",
                name, request.getMaxLengthBytes(), request.getMaxAgeSeconds());

        if (streamEnvironment.streamExists(name)) {
            throw new IllegalArgumentException("El stream '" + name + "' ya existe en el clúster RabbitMQ.");
        }

        long maxBytes = request.getMaxLengthBytes() != null ? request.getMaxLengthBytes() : 104_857_600L;
        long maxAge = request.getMaxAgeSeconds() != null ? request.getMaxAgeSeconds() : 604_800L;
        long maxSeg = request.getMaxSegmentSizeBytes() != null ? request.getMaxSegmentSizeBytes() : 52_428_800L;

        streamEnvironment.streamCreator()
                .stream(name)
                .maxLengthBytes(ByteCapacity.B(maxBytes))
                .maxAge(Duration.ofSeconds(maxAge))
                .maxSegmentSizeBytes(ByteCapacity.B(maxSeg))
                .create();

        log.info("✅ [StreamAdminService] Stream '{}' creado exitosamente.", name);

        return StreamDetailResponseDTO.builder()
                .name(name)
                .type("stream")
                .exists(true)
                .firstOffset(-1L)
                .committedChunkId(-1L)
                .messageCount(0)
                .consumerCount(0)
                .maxLengthBytes(maxBytes)
                .maxAgeSeconds(maxAge)
                .status("CREADO_EXITOSAMENTE")
                .build();
    }

    @Override
    public StreamDetailResponseDTO getStreamDetails(String streamName) {
        if (!streamEnvironment.streamExists(streamName)) {
            throw new NoSuchElementException("El stream '" + streamName + "' no existe en el clúster RabbitMQ.");
        }

        long firstOffset = -1L;
        long committedChunkId = -1L;
        try {
            StreamStats stats = streamEnvironment.queryStreamStats(streamName);
            try {
                firstOffset = stats.firstOffset();
            } catch (Exception ignored) {
                firstOffset = -1L;
            }
            try {
                committedChunkId = stats.committedChunkId();
            } catch (Exception ignored) {
                committedChunkId = -1L;
            }
        } catch (Exception e) {
            log.debug("ℹ️ [StreamAdminService] Sin estadísticas de offset para '{}': {}", streamName, e.getMessage());
        }

        int messageCount = 0;
        int consumerCount = 0;
        try {
            Properties props = rabbitAdmin.getQueueProperties(streamName);
            if (props != null) {
                Object msgObj = props.get(RabbitAdmin.QUEUE_MESSAGE_COUNT);
                if (msgObj != null) messageCount = Integer.parseInt(msgObj.toString());
                Object consObj = props.get(RabbitAdmin.QUEUE_CONSUMER_COUNT);
                if (consObj != null) consumerCount = Integer.parseInt(consObj.toString());
            }
        } catch (Exception e) {
            log.debug("ℹ️ [StreamAdminService] No se pudieron obtener queue properties para '{}': {}", streamName, e.getMessage());
        }

        return StreamDetailResponseDTO.builder()
                .name(streamName)
                .type("stream")
                .exists(true)
                .firstOffset(firstOffset)
                .committedChunkId(committedChunkId)
                .messageCount(messageCount)
                .consumerCount(consumerCount)
                .status("ACTIVO")
                .build();
    }

    @Override
    public StreamDetailResponseDTO updateStreamConfig(String streamName, UpdateStreamConfigRequestDTO request) {
        if (request.getMaxLengthBytes() == null && request.getMaxAgeSeconds() == null) {
            throw new IllegalArgumentException("Debe indicar al menos 'maxLengthBytes' o 'maxAgeSeconds' para actualizar la configuración.");
        }

        if (!streamEnvironment.streamExists(streamName)) {
            throw new NoSuchElementException("El stream '" + streamName + "' no existe en el clúster RabbitMQ.");
        }

        String policyName = buildPolicyName(streamName);
        String encodedPolicy = URLEncoder.encode(policyName, StandardCharsets.UTF_8);
        String url = String.format("http://%s:%d/api/policies/%%2F/%s", rabbitHost, managementPort, encodedPolicy);

        Map<String, Object> definition = new LinkedHashMap<>();
        if (request.getMaxLengthBytes() != null) {
            definition.put("max-length-bytes", request.getMaxLengthBytes());
        }
        if (request.getMaxAgeSeconds() != null) {
            definition.put("max-age", request.getMaxAgeSeconds() + "s");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("pattern", "^" + escapeErlangRegex(streamName) + "$");
        body.put("definition", definition);
        body.put("priority", 10);
        body.put("apply-to", "queues");

        try {
            String jsonBody = objectMapper.writeValueAsString(body);
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Authorization", buildBasicAuthHeader())
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 201 && response.statusCode() != 204 && response.statusCode() != 200) {
                throw new IllegalStateException("RabbitMQ Management API respondió HTTP " + response.statusCode() + ": " + response.body());
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo aplicar política de retención en RabbitMQ Management API: " + e.getMessage(), e);
        }

        log.info("✅ [StreamAdminService] Configuración del stream '{}' actualizada vía política '{}'.", streamName, policyName);

        StreamDetailResponseDTO details = getStreamDetails(streamName);
        details.setMaxLengthBytes(request.getMaxLengthBytes());
        details.setMaxAgeSeconds(request.getMaxAgeSeconds());
        details.setStatus("CONFIGURACION_ACTUALIZADA");
        details.setPolicyApplied(policyName);
        return details;
    }

    @Override
    public boolean deleteStream(String streamName) {
        log.warn("🗑️ [StreamAdminService] Solicitud para eliminar stream: {}", streamName);
        if (!streamEnvironment.streamExists(streamName)) {
            return false;
        }

        streamEnvironment.deleteStream(streamName);
        cleanupPolicyBestEffort(streamName);
        log.info("✅ [StreamAdminService] Stream '{}' eliminado exitosamente del clúster.", streamName);
        return true;
    }

    private void cleanupPolicyBestEffort(String streamName) {
        String policyName = buildPolicyName(streamName);
        String encodedPolicy = URLEncoder.encode(policyName, StandardCharsets.UTF_8);
        String url = String.format("http://%s:%d/api/policies/%%2F/%s", rabbitHost, managementPort, encodedPolicy);
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(3))
                    .header("Authorization", buildBasicAuthHeader())
                    .DELETE()
                    .build();
            httpClient.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {
        }
    }

    private String buildPolicyName(String streamName) {
        return "rednorte-stream-cfg-" + streamName;
    }

    private String escapeErlangRegex(String value) {
        return value.replaceAll("([\\\\.^$|?*+()\\[\\]{}])", "\\\\$1");
    }

    private String buildBasicAuthHeader() {
        String creds = rabbitUser + ":" + (rabbitPassword != null ? rabbitPassword : "");
        return "Basic " + Base64.getEncoder().encodeToString(creds.getBytes(StandardCharsets.UTF_8));
    }
}
