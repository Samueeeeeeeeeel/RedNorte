package cl.duoc.rednorte.admin.controller;

import cl.duoc.rednorte.admin.dto.CreateBindingRequestDTO;
import cl.duoc.rednorte.admin.dto.CreateExchangeRequestDTO;
import cl.duoc.rednorte.admin.dto.RabbitOperationResponseDTO;
import cl.duoc.rednorte.admin.service.RabbitAdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controlador REST para la administración de Exchanges y Bindings en RabbitMQ.
 */
@RestController
@RequestMapping(path = {"/api/admin", "/api/admin/rabbitmq"})
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ADMIN', 'Administrador', 'ROLE_ADMINISTRADOR') or hasRole('ADMIN')")
@RequiredArgsConstructor
@Slf4j
public class RabbitTopologyAdminController {

    private final RabbitAdminService rabbitAdminService;

    @PostMapping("/exchanges")
    public ResponseEntity<RabbitOperationResponseDTO> createExchange(@Valid @RequestBody CreateExchangeRequestDTO request) {
        log.info("📡 [REST API] Solicitud POST recibida para crear exchange: {} (tipo: {})",
                request.getName(), request.getType());

        rabbitAdminService.createExchange(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Exchange '" + request.getName() + "' (tipo " + request.getType() + ") creado exitosamente.")
                        .resource(request.getName())
                        .data(request)
                        .build()
        );
    }

    @PostMapping("/bindings")
    public ResponseEntity<RabbitOperationResponseDTO> createBinding(@Valid @RequestBody CreateBindingRequestDTO request) {
        log.info("📡 [REST API] Solicitud POST recibida para crear binding entre '{}' y '{}'",
                request.getQueueName(), request.getExchangeName());

        rabbitAdminService.createBinding(request);

        return ResponseEntity.status(HttpStatus.CREATED).body(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Binding creado exitosamente: Cola '" + request.getQueueName() +
                                 "' enlazada a Exchange '" + request.getExchangeName() +
                                 "' con Routing Key '" + request.getRoutingKey() + "'.")
                        .resource(request.getQueueName() + " -> " + request.getExchangeName())
                        .data(request)
                        .build()
        );
    }

    @DeleteMapping("/exchanges/{name}")
    public ResponseEntity<RabbitOperationResponseDTO> deleteExchange(@PathVariable("name") String name) {
        log.info("📡 [REST API] Solicitud DELETE recibida para exchange: {}", name);
        boolean deleted = rabbitAdminService.deleteExchange(name);

        if (!deleted) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
                    RabbitOperationResponseDTO.builder()
                            .success(false)
                            .message("No se encontró o no se pudo eliminar el exchange '" + name + "'.")
                            .resource(name)
                            .build()
            );
        }

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Exchange '" + name + "' eliminado exitosamente del broker.")
                        .resource(name)
                        .build()
        );
    }

    @DeleteMapping("/bindings")
    public ResponseEntity<RabbitOperationResponseDTO> deleteBinding(@Valid @RequestBody CreateBindingRequestDTO request) {
        log.info("📡 [REST API] Solicitud DELETE recibida para binding entre '{}' y '{}'",
                request.getQueueName(), request.getExchangeName());

        rabbitAdminService.deleteBinding(request);

        return ResponseEntity.ok(
                RabbitOperationResponseDTO.builder()
                        .success(true)
                        .message("Binding eliminado exitosamente: Cola '" + request.getQueueName() +
                                "' desenlazada de Exchange '" + request.getExchangeName() +
                                "' con Routing Key '" + request.getRoutingKey() + "'.")
                        .resource(request.getQueueName() + " -> " + request.getExchangeName())
                        .data(request)
                        .build()
        );
    }
}
