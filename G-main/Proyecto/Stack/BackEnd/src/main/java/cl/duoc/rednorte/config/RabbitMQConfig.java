package cl.duoc.rednorte.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class RabbitMQConfig {

    // ── Exchanges ──────────────────────────────────────────────────────────
    public static final String TRIAGE_EXCHANGE   = "rednorte.triage.exchange";
    public static final String FARMACIA_EXCHANGE = "rednorte.farmacia.exchange";
    public static final String NOTIF_EXCHANGE    = "rednorte.notif.exchange";
    public static final String AUDIT_EXCHANGE    = "rednorte.audit.exchange";
    public static final String DLX_EXCHANGE      = "rednorte.dlx.exchange";

    // ── Colas ──────────────────────────────────────────────────────────────
    public static final String QUEUE_TRIAGE_CRITICO   = "queue.triage.alertas_criticas";
    public static final String QUEUE_TRIAGE_SYNC      = "queue.triage.sincronizacion";
    public static final String QUEUE_FARMACIA_DISP    = "queue.farmacia.dispensacion";
    public static final String QUEUE_FARMACIA_STOCK   = "queue.farmacia.inventario";
    public static final String QUEUE_DOCS_PDF         = "queue.documentos.generador_pdf";
    public static final String QUEUE_NOTIF_EMAIL      = "queue.notificaciones.email";
    public static final String QUEUE_NOTIF_DLQ        = "queue.notificaciones.email.dlq";
    public static final String QUEUE_AUDIT_LOGS       = "queue.auditoria.logs";

    public static final String ROUTING_KEY_DLQ_EMAIL  = "dlq.email";

    // ── Beans de Exchanges ─────────────────────────────────────────────────
    @Bean
    public TopicExchange triageExchange() {
        return new TopicExchange(TRIAGE_EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange farmaciaExchange() {
        return new TopicExchange(FARMACIA_EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange notifExchange() {
        return new TopicExchange(NOTIF_EXCHANGE, true, false);
    }

    @Bean
    public FanoutExchange auditExchange() {
        return new FanoutExchange(AUDIT_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    // ── Beans de Colas ─────────────────────────────────────────────────────
    @Bean
    public Queue queueTriageCritico() {
        return QueueBuilder.durable(QUEUE_TRIAGE_CRITICO).build();
    }

    @Bean
    public Queue queueTriageSync() {
        return QueueBuilder.durable(QUEUE_TRIAGE_SYNC).ttl(120000).build();
    }

    @Bean
    public Queue queueFarmaciaDispensacion() {
        return QueueBuilder.durable(QUEUE_FARMACIA_DISP).build();
    }

    @Bean
    public Queue queueFarmaciaInventario() {
        return QueueBuilder.durable(QUEUE_FARMACIA_STOCK).build();
    }

    @Bean
    public Queue queueDocumentosPdf() {
        return QueueBuilder.durable(QUEUE_DOCS_PDF).ttl(600000).build();
    }

    @Bean
    public Queue queueNotificacionesEmail() {
        return QueueBuilder.durable(QUEUE_NOTIF_EMAIL)
                .deadLetterExchange(DLX_EXCHANGE)
                .deadLetterRoutingKey(ROUTING_KEY_DLQ_EMAIL)
                .ttl(300000)
                .build();
    }

    @Bean
    public Queue queueNotificacionesDLQ() {
        return QueueBuilder.durable(QUEUE_NOTIF_DLQ).build();
    }

    @Bean
    public Queue queueAuditLogs() {
        return QueueBuilder.durable(QUEUE_AUDIT_LOGS).build();
    }

    // ── Bindings ───────────────────────────────────────────────────────────
    @Bean
    public Binding bindingTriageCritico() {
        return BindingBuilder.bind(queueTriageCritico()).to(triageExchange()).with("triage.critico.*");
    }

    @Bean
    public Binding bindingTriageSync() {
        return BindingBuilder.bind(queueTriageSync()).to(triageExchange()).with("triage.#");
    }

    @Bean
    public Binding bindingFarmaciaDisp() {
        return BindingBuilder.bind(queueFarmaciaDispensacion()).to(farmaciaExchange()).with("farmacia.receta.*");
    }

    @Bean
    public Binding bindingFarmaciaStock() {
        return BindingBuilder.bind(queueFarmaciaInventario()).to(farmaciaExchange()).with("farmacia.receta.*");
    }

    @Bean
    public Binding bindingDocsPdf() {
        return BindingBuilder.bind(queueDocumentosPdf()).to(farmaciaExchange()).with("farmacia.#");
    }

    @Bean
    public Binding bindingNotifEmail() {
        return BindingBuilder.bind(queueNotificacionesEmail()).to(notifExchange()).with("notif.email.*");
    }

    @Bean
    public Binding bindingNotifDLQ() {
        return BindingBuilder.bind(queueNotificacionesDLQ()).to(deadLetterExchange()).with(ROUTING_KEY_DLQ_EMAIL);
    }

    @Bean
    public Binding bindingAudit() {
        return BindingBuilder.bind(queueAuditLogs()).to(auditExchange());
    }

    // ── Configuración de Serialización y Listener Container Factory ─────────
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter());
        template.setMandatory(true);
        return template;
    }

    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        RabbitAdmin admin = new RabbitAdmin(connectionFactory);
        admin.setAutoStartup(true);
        return admin;
    }

    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(jsonMessageConverter());
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        factory.setPrefetchCount(10);
        return factory;
    }
}
