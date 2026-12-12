package cl.duoc.rednorte.admin;

import cl.duoc.rednorte.admin.controller.RabbitAdminController;
import cl.duoc.rednorte.admin.controller.RabbitTopologyAdminController;
import cl.duoc.rednorte.admin.controller.StreamAdminController;
import cl.duoc.rednorte.admin.dto.CreateBindingRequestDTO;
import cl.duoc.rednorte.admin.dto.CreateExchangeRequestDTO;
import cl.duoc.rednorte.admin.dto.CreateStreamRequestDTO;
import cl.duoc.rednorte.admin.dto.StreamDetailResponseDTO;
import cl.duoc.rednorte.admin.dto.UpdateStreamConfigRequestDTO;
import cl.duoc.rednorte.admin.exception.RabbitAdminExceptionHandler;
import cl.duoc.rednorte.admin.service.RabbitAdminService;
import cl.duoc.rednorte.admin.service.StreamAdminService;
import cl.duoc.rednorte.auth_service.security.CustomUserDetailsService;
import cl.duoc.rednorte.auth_service.security.JwtAuthenticationFilter;
import cl.duoc.rednorte.auth_service.security.JwtTokenProvider;
import cl.duoc.rednorte.auth_service.security.SecurityConfig;
import cl.duoc.rednorte.consumer.DeadLetterQueueConsumer;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {
        RabbitAdminController.class,
        RabbitTopologyAdminController.class,
        StreamAdminController.class
})
@ContextConfiguration(classes = {
        AdminMessagingAndStreamsTest.MinimalAdminTestApp.class,
        RabbitAdminController.class,
        RabbitTopologyAdminController.class,
        StreamAdminController.class,
        RabbitAdminExceptionHandler.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class
})
class AdminMessagingAndStreamsTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class MinimalAdminTestApp {
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RabbitAdminService rabbitAdminService;

    @MockitoBean
    private StreamAdminService streamAdminService;

    @MockitoBean
    private DeadLetterQueueConsumer deadLetterQueueConsumer;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    // ── RabbitMQ Topology Admin (Exchanges & Bindings) ───────────────────────

    @Test
    @WithMockUser(authorities = {"ROLE_ADMIN"})
    @DisplayName("EFT-Admin: POST y DELETE /api/admin/exchanges")
    void adminCanCreateAndDeleteExchange() throws Exception {
        doNothing().when(rabbitAdminService).createExchange(any(CreateExchangeRequestDTO.class));
        when(rabbitAdminService.deleteExchange("ex.eft.test")).thenReturn(true);
        when(rabbitAdminService.deleteExchange("ex.inexistente")).thenReturn(false);

        mockMvc.perform(post("/api/admin/exchanges")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ex.eft.test\",\"type\":\"topic\",\"durable\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(delete("/api/admin/exchanges/ex.eft.test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(delete("/api/admin/exchanges/ex.inexistente"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @WithMockUser(authorities = {"ROLE_ADMIN"})
    @DisplayName("EFT-Admin: POST y DELETE /api/admin/bindings")
    void adminCanCreateAndDeleteBinding() throws Exception {
        doNothing().when(rabbitAdminService).createBinding(any(CreateBindingRequestDTO.class));
        doNothing().when(rabbitAdminService).deleteBinding(any(CreateBindingRequestDTO.class));

        String payload = "{\"queueName\":\"q.eft.test\",\"exchangeName\":\"ex.eft.test\",\"routingKey\":\"eft.rk.*\"}";

        mockMvc.perform(post("/api/admin/bindings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(delete("/api/admin/bindings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @WithMockUser(authorities = {"ROLE_PACIENTE"})
    @DisplayName("EFT-Security: Usuario no admin no puede administrar exchanges ni streams (403)")
    void nonAdminForbiddenOnAdminEndpoints() throws Exception {
        mockMvc.perform(delete("/api/admin/exchanges/ex.eft.test"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/streams"))
                .andExpect(status().isForbidden());
    }

    // ── Stream Admin Microservice (CRUD + Config) ────────────────────────────

    @Test
    @WithMockUser(authorities = {"ROLE_ADMIN"})
    @DisplayName("EFT-Streams: CRUD completo y modificación de configuración en /api/admin/streams")
    void adminCanManageStreamsLifecycle() throws Exception {
        when(streamAdminService.listStreams()).thenReturn(List.of(
                Map.of("name", "rednorte.eventos.hospitalarios", "type", "stream", "messages", 10)
        ));
        when(streamAdminService.createStream(any(CreateStreamRequestDTO.class))).thenReturn(
                StreamDetailResponseDTO.builder()
                        .name("eft.test.stream")
                        .type("stream")
                        .exists(true)
                        .status("CREADO_EXITOSAMENTE")
                        .build()
        );
        when(streamAdminService.getStreamDetails("eft.test.stream")).thenReturn(
                StreamDetailResponseDTO.builder()
                        .name("eft.test.stream")
                        .type("stream")
                        .exists(true)
                        .firstOffset(0L)
                        .status("ACTIVO")
                        .build()
        );
        when(streamAdminService.getStreamDetails("stream.inexistente"))
                .thenThrow(new NoSuchElementException("El stream no existe."));
        when(streamAdminService.updateStreamConfig(eq("eft.test.stream"), any(UpdateStreamConfigRequestDTO.class)))
                .thenReturn(StreamDetailResponseDTO.builder()
                        .name("eft.test.stream")
                        .type("stream")
                        .exists(true)
                        .maxLengthBytes(209715200L)
                        .maxAgeSeconds(86400L)
                        .status("CONFIGURACION_ACTUALIZADA")
                        .policyApplied("rednorte-stream-cfg-eft.test.stream")
                        .build());
        when(streamAdminService.deleteStream("eft.test.stream")).thenReturn(true);
        when(streamAdminService.deleteStream("stream.inexistente")).thenReturn(false);

        mockMvc.perform(get("/api/admin/streams"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(post("/api/admin/streams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"eft.test.stream\",\"maxLengthBytes\":104857600,\"maxAgeSeconds\":604800}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("eft.test.stream"));

        mockMvc.perform(post("/api/admin/streams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"bad name!\",\"maxLengthBytes\":100}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists());

        mockMvc.perform(get("/api/admin/streams/eft.test.stream"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVO"));

        mockMvc.perform(get("/api/admin/streams/stream.inexistente"))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/admin/streams/eft.test.stream/config")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxLengthBytes\":209715200,\"maxAgeSeconds\":86400}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIGURACION_ACTUALIZADA"));

        mockMvc.perform(delete("/api/admin/streams/eft.test.stream"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(delete("/api/admin/streams/stream.inexistente"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false));
    }

    // ── Dead Letter Queue Consumer ───────────────────────────────────────────

    @Test
    @DisplayName("EFT-DLQ: DeadLetterQueueConsumer procesa mensaje, registra x-death y hace basicAck")
    void dlqConsumerLogsAndAcksFailedMessage() throws Exception {
        DeadLetterQueueConsumer consumer = new DeadLetterQueueConsumer();
        Channel channel = mock(Channel.class);

        MessageProperties props = new MessageProperties();
        props.setDeliveryTag(42L);
        props.setHeader("x-death", List.of(Map.of(
                "reason", "expired",
                "queue", "queue.notificaciones.email",
                "count", 1L
        )));

        Message msg = new Message("{\"email\":\"paciente@rednorte.cl\",\"error\":\"SMTP timeout\"}".getBytes(StandardCharsets.UTF_8), props);
        consumer.procesarMensajeFallidoDLQ(msg, channel);

        verify(channel, times(1)).basicAck(42L, false);
        List<Map<String, Object>> history = consumer.obtenerEventosRecientesDLQ();
        assertEquals(1, history.size());
        assertEquals("expired", history.get(0).get("reason"));
        assertEquals("queue.notificaciones.email", history.get(0).get("originQueue"));
    }
}
