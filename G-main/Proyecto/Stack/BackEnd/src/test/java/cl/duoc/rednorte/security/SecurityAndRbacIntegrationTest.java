package cl.duoc.rednorte.security;

import cl.duoc.rednorte.admin.controller.RabbitAdminController;
import cl.duoc.rednorte.admin.dto.QueueDetailResponseDTO;
import cl.duoc.rednorte.admin.service.RabbitAdminService;
import cl.duoc.rednorte.auth_service.controller.AuthController;
import cl.duoc.rednorte.auth_service.repository.UsuarioRepository;
import cl.duoc.rednorte.auth_service.security.CustomUserDetailsService;
import cl.duoc.rednorte.auth_service.security.JwtAuthenticationFilter;
import cl.duoc.rednorte.auth_service.security.JwtTokenProvider;
import cl.duoc.rednorte.auth_service.security.SecurityConfig;
import cl.duoc.rednorte.auth_service.service.AuthService;
import cl.duoc.rednorte.auth_service.service.OtpService;
import cl.duoc.rednorte.farmacia.controller.FarmaciaController;
import cl.duoc.rednorte.farmacia.repository.DispensacionRecetaRepository;
import cl.duoc.rednorte.farmacia.repository.InventarioFarmaciaRepository;
import cl.duoc.rednorte.service.FirebaseEventPublisher;
import cl.duoc.rednorte.service.PdfGeneratorService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        RabbitAdminController.class,
        AuthController.class,
        FarmaciaController.class
})
@ContextConfiguration(classes = {
        SecurityAndRbacIntegrationTest.MinimalWebTestApp.class,
        RabbitAdminController.class,
        AuthController.class,
        FarmaciaController.class,
        SecurityConfig.class,
        JwtAuthenticationFilter.class
})
class SecurityAndRbacIntegrationTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class MinimalWebTestApp {
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RabbitAdminService rabbitAdminService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private OtpService otpService;

    @MockitoBean
    private UsuarioRepository usuarioRepository;

    @MockitoBean
    private DispensacionRecetaRepository dispensacionRepository;

    @MockitoBean
    private InventarioFarmaciaRepository inventarioRepository;

    @MockitoBean
    private PdfGeneratorService pdfGeneratorService;

    @MockitoBean
    private FirebaseEventPublisher firebaseEventPublisher;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    @DisplayName("MC-01: Petición anónima a /api/admin/queues debe ser rechazada (401/403)")
    void anonymousRabbitAdminShouldBeForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/queues/queue.triage.alertas"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = {"ROLE_PACIENTE"})
    @DisplayName("MC-01: Usuario sin privilegios administrativos no puede consultar colas RabbitMQ (403)")
    void patientCannotAccessRabbitAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/queues/queue.triage.alertas"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = {"ROLE_ADMIN"})
    @DisplayName("MC-01: Administrador autenticado puede consultar colas RabbitMQ (200)")
    void adminCanAccessRabbitAdmin() throws Exception {
        when(rabbitAdminService.getQueueDetails("queue.triage.alertas"))
                .thenReturn(QueueDetailResponseDTO.builder().name("queue.triage.alertas").build());

        mockMvc.perform(get("/api/admin/queues/queue.triage.alertas"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("MC-02: /api/auth/firebase-login con solo email sin idToken debe rechazar con 401")
    void firebaseLoginWithoutIdTokenShouldReturn401() throws Exception {
        mockMvc.perform(post("/api/auth/firebase-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@rednorte.cl\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("MC-05: /api/auth/resolver-rut anónimo debe bloquear enumeración pública de PII (403)")
    void anonymousRutResolutionShouldBeBlocked() throws Exception {
        mockMvc.perform(get("/api/auth/resolver-rut/12345678-9"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = {"ROLE_FARMACEUTICO"})
    @DisplayName("MC-04: Rol ROLE_FARMACEUTICO accede exitosamente al inventario de Farmacia (200)")
    void farmaceuticoRoleCanAccessInventory() throws Exception {
        when(inventarioRepository.findAllByOrderByPrincipioActivoAsc()).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/farmacia/inventario"))
                .andExpect(status().isOk());
    }
}
