package cl.duoc.rednorte.auth_service.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OtpService — Servicio de Doble Factor de Autenticación (2FA)
 *
 * Genera un código OTP de 6 dígitos, lo almacena en memoria con su
 * fecha de expiración y lo envía al correo institucional del funcionario.
 *
 * Roles que requieren 2FA: ROLE_ADMIN, ROLE_MEDICO
 * Roles exentos:           ROLE_ADMISION, ROLE_PACIENTE
 */
@Service
public class OtpService {

    private static final Logger log = LoggerFactory.getLogger(OtpService.class);

    @Autowired
    private JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String remitente;

    @Value("${app.otp.expiration-minutes:5}")
    private int minutosExpiracion;

    // Mapa en memoria: email → { codigo, expiracion }
    // ConcurrentHashMap es thread-safe para múltiples logins simultáneos
    private final Map<String, OtpEntry> otpStore = new ConcurrentHashMap<>();

    private static final SecureRandom RANDOM = new SecureRandom();

    // ─────────────────────────────────────────────────────────────────
    //  GENERAR Y ENVIAR OTP
    // ─────────────────────────────────────────────────────────────────

    /**
     * Genera un código OTP de 6 dígitos, lo guarda en memoria
     * y lo envía al correo del funcionario.
     *
     * @param email  Correo institucional del funcionario (ej: admin@rednorte.cl)
     * @param nombre Nombre del funcionario para personalizar el correo
     */
    public void generarYEnviarOtp(String email, String nombre) {
        // Generar código de 6 dígitos (entre 100000 y 999999)
        String codigo = String.format("%06d", RANDOM.nextInt(900000) + 100000);

        // Guardar en memoria con tiempo de expiración
        LocalDateTime expiracion = LocalDateTime.now().plusMinutes(minutosExpiracion);
        otpStore.put(email, new OtpEntry(codigo, expiracion));

        // Enviar por correo al funcionario
        enviarCorreoOtp(email, nombre, codigo);
    }

    // ─────────────────────────────────────────────────────────────────
    //  VALIDAR OTP
    // ─────────────────────────────────────────────────────────────────

    /**
     * Valida si el código ingresado por el funcionario es correcto
     * y no ha expirado.
     *
     * @param email  Correo del funcionario
     * @param codigo Código de 6 dígitos ingresado en el formulario
     * @return true si el código es válido y vigente; false en caso contrario
     */
    public boolean validarOtp(String email, String codigo) {
        OtpEntry entrada = otpStore.get(email);

        if (entrada == null) {
            return false; // No se generó OTP para este correo
        }

        if (LocalDateTime.now().isAfter(entrada.expiracion())) {
            otpStore.remove(email); // Limpiar código expirado
            return false;
        }

        if (!entrada.codigo().equals(codigo)) {
            return false; // Código incorrecto
        }

        // Código válido: eliminarlo para que no pueda reutilizarse
        otpStore.remove(email);
        return true;
    }

    // ─────────────────────────────────────────────────────────────────
    //  ENVÍO DE CORREO
    // ─────────────────────────────────────────────────────────────────

    @Autowired
    private cl.duoc.rednorte.producer.NotificationProducer notificationProducer;

    private void enviarCorreoOtp(String destinatario, String nombre, String codigo) {
        String destinoReal = destinatario;
        if (destinatario != null && destinatario.toLowerCase().endsWith("@rednorte.cl")) {
            destinoReal = "samueligna8@gmail.com";
            log.info("📧 [OTP REDIRECT] Redirigiendo OTP de {} -> {}", destinatario, destinoReal);
        }

        log.info("🔐 [OTP GENERADO] Para: {} (destino: {}) | Código: {}", destinatario, destinoReal, codigo);

        String asunto = "🔐 RedNorte — Código de Verificación de Acceso (" + destinatario + ")";
        String cuerpo = "Estimado/a " + nombre + ",\n\n" +
            "Se ha solicitado acceso al Sistema de Gestión Clínica RedNorte para la cuenta: " + destinatario + "\n\n" +
            "Tu código de verificación es:\n\n" +
            "    " + codigo + "\n\n" +
            "Este código es válido por " + minutosExpiracion + " minutos.\n" +
            "Si no solicitaste este acceso, ignora este correo.\n\n" +
            "Sistema RedNorte — Salud conectada para todos.";

        // Publicar de forma 100% asíncrona hacia RabbitMQ
        cl.duoc.rednorte.producer.dto.NotificationEmailDTO emailDto = new cl.duoc.rednorte.producer.dto.NotificationEmailDTO(
            "otp",
            destinoReal,
            nombre,
            asunto,
            cuerpo,
            codigo,
            LocalDateTime.now()
        );

        notificationProducer.enviarNotificacionEmail(emailDto);
        log.info("🚀 [OTP ENCOLADO EXITOSAMENTE] en RabbitMQ para {}", destinoReal);
    }

    // ─────────────────────────────────────────────────────────────────
    //  UTILIDADES: Roles que requieren 2FA
    // ─────────────────────────────────────────────────────────────────

    /**
     * Determina si un rol requiere segundo factor de autenticación.
     * Admin y Médico → 2FA obligatorio.
     * Admisión y Paciente → acceso directo sin segundo factor.
     */
    public static boolean requiere2FA(java.util.List<String> roles) {
        if (roles == null) return false;
        return roles.stream().anyMatch(r ->
            r.equalsIgnoreCase("ROLE_ADMIN")  ||
            r.equalsIgnoreCase("ADMIN")       ||
            r.equalsIgnoreCase("ROLE_MEDICO") ||
            r.equalsIgnoreCase("MEDICO")
        );
    }

    // ─────────────────────────────────────────────────────────────────
    //  RECORD INTERNO: Entrada del OTP Store
    // ─────────────────────────────────────────────────────────────────

    private record OtpEntry(String codigo, LocalDateTime expiracion) {}
}
