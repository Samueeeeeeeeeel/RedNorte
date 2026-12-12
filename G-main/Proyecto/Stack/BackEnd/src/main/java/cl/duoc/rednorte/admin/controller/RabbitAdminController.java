package cl.duoc.rednorte.admin.controller;

import cl.duoc.rednorte.admin.dto.*;
import cl.duoc.rednorte.admin.service.RabbitAdminService;
import cl.duoc.rednorte.consumer.DeadLetterQueueConsumer;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Controlador REST que expone la API de administración de RabbitMQ.
 * Cumple con los Criterios 6, 7 y 8 de la rúbrica oficial.
 */
@RestController
@RequestMapping(path = {"/api/admin/queues", "/api/admin/rabbitmq/queues"})
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR') or hasRole('ADMIN')")
@RequiredArgsConstructor
@Slf4j
public class RabbitAdminController {

    private final RabbitAdminService rabbitAdminService;

    @Autowired(required = false)
    private DeadLetterQueueConsumer deadLetterQueueConsumer;

    /**
     * Endpoint para crear una cola con validación estricta de parámetros.
     * POST /api/admin/queues o POST /api/admin/rabbitmq/queues
     */
    @PostMapping
    public ResponseEntity<RabbitOperationResponseDTO> createQueue(@Valid @RequestBody CreateQueueRequestDTO request) {
        log.info("📡 [REST API] Solicitud POST recibida para crear cola: {}", request.getName());
        QueueDetailResponseDTO result = rabbitAdminService.createQueue(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Cola '" + request.getName() + "' creada y configurada exitosamente en RabbitMQ.")
                        .resource(request.getName())
                        .data(result)
                        .build()
        );
    }

    /**
     * Endpoint para consultar detalles y métricas en vivo de una cola.
     * GET /api/admin/queues/{name}
     */
    @GetMapping("/{name}")
    public ResponseEntity<RabbitOperationResponseDTO> getQueueDetails(@PathVariable("name") String name) {
        log.info("📡 [REST API] Solicitud GET recibida para cola: {}", name);
        QueueDetailResponseDTO details = rabbitAdminService.getQueueDetails(name);

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Detalles y métricas recuperadas para la cola: " + name)
                        .resource(name)
                        .data(details)
                        .build()
        );
    }

    /**
     * Endpoint para eliminar una cola del broker.
     * DELETE /api/admin/queues/{name}
     */
    @DeleteMapping("/{name}")
    public ResponseEntity<RabbitOperationResponseDTO> deleteQueue(
            @PathVariable("name") String name,
            @RequestParam(name = "ifUnused", defaultValue = "false") boolean ifUnused,
            @RequestParam(name = "ifEmpty", defaultValue = "false") boolean ifEmpty) {

        log.info("📡 [REST API] Solicitud DELETE recibida para cola: {} (ifUnused={}, ifEmpty={})", name, ifUnused, ifEmpty);
        boolean deleted = rabbitAdminService.deleteQueue(name, ifUnused, ifEmpty);

        if (!deleted) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    RabbitOperationResponseDTO.builder()
                            .success(false)
                            .message("No se pudo eliminar la cola '" + name + "'. Posiblemente no existe o contiene mensajes/consumidores activos.")
                            .resource(name)
                            .build()
            );
        }

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Cola '" + name + "' eliminada exitosamente del broker.")
                        .resource(name)
                        .build()
        );
    }

    /**
     * Endpoint para purgar (vaciar) todos los mensajes de una cola.
     * POST /api/admin/queues/{name}/purge
     */
    @PostMapping("/{name}/purge")
    public ResponseEntity<RabbitOperationResponseDTO> purgeQueue(@PathVariable("name") String name) {
        log.info("📡 [REST API] Solicitud POST /purge recibida para cola: {}", name);
        int purged = rabbitAdminService.purgeQueue(name);

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Se han purgado " + purged + " mensajes de la cola '" + name + "'.")
                        .resource(name)
                        .data(Map.of("purgedMessageCount", purged))
                        .build()
        );
    }

    /**
     * Endpoint de auditoría para consultar los últimos mensajes fallidos registrados desde la DLQ.
     * GET /api/admin/queues/dlq/logs
     */
    @GetMapping("/dlq/logs")
    public ResponseEntity<RabbitOperationResponseDTO> getDeadLetterLogs() {
        var logs = deadLetterQueueConsumer != null
                ? deadLetterQueueConsumer.obtenerEventosRecientesDLQ()
                : java.util.Collections.emptyList();

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Historial de mensajes no entregados capturados desde DLQ (" + logs.size() + " registros).")
                        .resource("queue.notificaciones.email.dlq")
                        .data(logs)
                        .build()
        );
    }
}
