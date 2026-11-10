package cl.duoc.rednorte.config;

import com.rabbitmq.stream.Address;
import com.rabbitmq.stream.Environment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.rabbit.stream.producer.RabbitStreamTemplate;
import org.springframework.amqp.support.converter.MessageConverter;

import java.time.Duration;

@Configuration
public class RabbitStreamConfig {

    private static final Logger log = LoggerFactory.getLogger(RabbitStreamConfig.class);

    @Value("${spring.rabbitmq.host:localhost}")
    private String rabbitHost;

    @Value("${spring.rabbitmq.stream.port:5552}")
    private int streamPort;

    @Value("${spring.rabbitmq.username:rednorte_admin}")
    private String rabbitUser;

    @Value("${spring.rabbitmq.password:rednorte_secure_pass_2026}")
    private String rabbitPassword;

    // ── Streams Oficiales Evaluación 3 (Append-Only Logs) ──────────────────
    // Propuesta 4: Servicio de Laboratorio Clínico (LIS) y Valores de Pánico
    public static final String STREAM_LAB_RESULTADOS       = "rednorte.laboratorio.resultados";
    public static final String STREAM_TRIAGE_ESCALAMIENTOS = "rednorte.triage.escalamientos";

    // Propuesta 3: Dashboard Operativo en Vivo de Capacidad y Saturación
    public static final String STREAM_HOSPITAL_EVENTOS     = "rednorte.eventos.hospitalarios";

    @Bean(destroyMethod = "close")
    public Environment rabbitStreamEnvironment() {
        log.info("🌊 Inicializando RabbitMQ Stream Environment en {}:{} (Protocolo Binario Streams)", rabbitHost, streamPort);
        Address entrypoint = new Address(rabbitHost, streamPort);
        boolean isLocalhost = "localhost".equalsIgnoreCase(rabbitHost) || "127.0.0.1".equals(rabbitHost);
        return Environment.builder()
                .host(entrypoint.host())
                .port(entrypoint.port())
                .username(rabbitUser)
                .password(rabbitPassword)
                .addressResolver(address -> isLocalhost ? entrypoint : address)
                .recoveryBackOffDelayPolicy(com.rabbitmq.stream.BackOffDelayPolicy.fixed(Duration.ofSeconds(3)))
                .lazyInitialization(true)
                .build();
    }

    @Bean
    public RabbitStreamTemplate labResultadosStreamTemplate(Environment env, MessageConverter jsonMessageConverter) {
        RabbitStreamTemplate template = new RabbitStreamTemplate(env, STREAM_LAB_RESULTADOS);
        template.setMessageConverter(jsonMessageConverter);
        return template;
    }

    @Bean
    public RabbitStreamTemplate triageEscalamientosStreamTemplate(Environment env, MessageConverter jsonMessageConverter) {
        RabbitStreamTemplate template = new RabbitStreamTemplate(env, STREAM_TRIAGE_ESCALAMIENTOS);
        template.setMessageConverter(jsonMessageConverter);
        return template;
    }

    @Bean
    public RabbitStreamTemplate hospitalEventosStreamTemplate(Environment env, MessageConverter jsonMessageConverter) {
        RabbitStreamTemplate template = new RabbitStreamTemplate(env, STREAM_HOSPITAL_EVENTOS);
        template.setMessageConverter(jsonMessageConverter);
        return template;
    }

    // ── Declaración Automática de Colas Tipo Stream (x-queue-type: stream) ──
    @Bean
    public Queue streamLabResultados() {
        return QueueBuilder.durable(STREAM_LAB_RESULTADOS)
                .stream()
                .withArgument("x-max-length-bytes", 500_000_000L) // 500 MB retención
                .withArgument("x-max-age", "604800s") // 7 días (equivalente exacto a Duration.ofDays(7))
                .withArgument("x-queue-leader-locator", "least-leaders")
                .build();
    }

    @Bean
    public Queue streamTriageEscalamientos() {
        return QueueBuilder.durable(STREAM_TRIAGE_ESCALAMIENTOS)
                .stream()
                .withArgument("x-max-length-bytes", 200_000_000L) // 200 MB retención
                .withArgument("x-max-age", "604800s")
                .withArgument("x-queue-leader-locator", "least-leaders")
                .build();
    }

    @Bean
    public Queue streamHospitalEventos() {
        return QueueBuilder.durable(STREAM_HOSPITAL_EVENTOS)
                .stream()
                .withArgument("x-max-length-bytes", 500_000_000L) // 500 MB retención
                .withArgument("x-max-age", "604800s")
                .withArgument("x-queue-leader-locator", "least-leaders")
                .build();
    }
}

