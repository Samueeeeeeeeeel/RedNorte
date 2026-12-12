package cl.duoc.rednorte.admin.controller;

import cl.duoc.rednorte.admin.dto.CreateStreamRequestDTO;
import cl.duoc.rednorte.admin.dto.RabbitOperationResponseDTO;
import cl.duoc.rednorte.admin.dto.StreamDetailResponseDTO;
import cl.duoc.rednorte.admin.dto.UpdateStreamConfigRequestDTO;
import cl.duoc.rednorte.admin.service.StreamAdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Microservicio Administrador de Streams (RabbitMQ Streams / Tópicos Append-Only).
 * Permite listar, crear, consultar métricas/offsets, modificar configuración de retención y eliminar streams.
 */
@RestController
@RequestMapping(path = {"/api/admin/streams", "/api/admin/streaming/topics"})
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR') or hasRole('ADMIN')")
@RequiredArgsConstructor
@Slf4j
public class StreamAdminController {

    private final StreamAdminService streamAdminService;

    @GetMapping
    public ResponseEntity<RabbitOperationResponseDTO> listStreams() {
        log.info("📡 [REST API] Solicitud GET recibida para listar streams del clúster");
        List<Map<String, Object>> streams = streamAdminService.listStreams();

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Listado de streams activos en el clúster (" + streams.size() + ").")
                        .resource("streams")
                        .data(streams)
                        .build()
        );
    }

    @PostMapping
    public ResponseEntity<RabbitOperationResponseDTO> createStream(@Valid @RequestBody CreateStreamRequestDTO request) {
        log.info("📡 [REST API] Solicitud POST recibida para crear stream: {}", request.getName());
        StreamDetailResponseDTO created = streamAdminService.createStream(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Stream '" + request.getName() + "' creado exitosamente en el clúster RabbitMQ Streams.")
                        .resource(request.getName())
                        .data(created)
                        .build()
        );
    }

    @GetMapping("/{name}")
    public ResponseEntity<RabbitOperationResponseDTO> getStreamDetails(@PathVariable("name") String name) {
        log.info("📡 [REST API] Solicitud GET recibida para stream: {}", name);
        StreamDetailResponseDTO details = streamAdminService.getStreamDetails(name);

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Detalles y estadísticas de offset recuperados para el stream: " + name)
                        .resource(name)
                        .data(details)
                        .build()
        );
    }

    @PutMapping("/{name}/config")
    public ResponseEntity<RabbitOperationResponseDTO> updateStreamConfig(
            @PathVariable("name") String name,
            @Valid @RequestBody UpdateStreamConfigRequestDTO request) {
        log.info("📡 [REST API] Solicitud PUT /config recibida para stream: {}", name);
        StreamDetailResponseDTO updated = streamAdminService.updateStreamConfig(name, request);

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Configuración de retención del stream '" + name + "' actualizada exitosamente.")
                        .resource(name)
                        .data(updated)
                        .build()
        );
    }

    @DeleteMapping("/{name}")
    public ResponseEntity<RabbitOperationResponseDTO> deleteStream(@PathVariable("name") String name) {
        log.info("📡 [REST API] Solicitud DELETE recibida para stream: {}", name);
        boolean deleted = streamAdminService.deleteStream(name);

        if (!deleted) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    RabbitOperationResponseDTO.builder()
                            .success(false)
                            .message("El stream '" + name + "' no existe en el clúster RabbitMQ.")
                            .resource(name)
                            .build()
            );
        }

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Stream '" + name + "' eliminado exitosamente del clúster.")
                        .resource(name)
                        .build()
        );
    }
}
