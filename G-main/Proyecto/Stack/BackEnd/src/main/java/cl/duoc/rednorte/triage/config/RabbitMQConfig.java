package cl.duoc.rednorte.triage.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE_NAME = "triage.exchange";
    public static final String QUEUE_NAME = "triage.medicos.queue";
    public static final String ROUTING_KEY = "triage.medicos.routing";

    // Cola con soporte de prioridades (1 a 5) para categorización clínica C1 a C5
    @Bean
    public Queue triageQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-max-priority", 5);
        return new Queue(QUEUE_NAME, true, false, false, args);
    }

    @Bean
    public DirectExchange triageExchange() {
        return new DirectExchange(EXCHANGE_NAME, true, false);
    }

    @Bean
    public Binding triageBinding(Queue triageQueue, DirectExchange triageExchange) {
        return BindingBuilder.bind(triageQueue).to(triageExchange).with(ROUTING_KEY);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter());
        return template;
    }
}
