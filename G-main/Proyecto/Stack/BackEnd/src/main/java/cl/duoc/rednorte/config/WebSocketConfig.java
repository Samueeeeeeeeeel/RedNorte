package cl.duoc.rednorte.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        // Prefijo para canales de difusión en tiempo real (Propuestas 4 y 3)
        config.enableSimpleBroker("/topic");
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Endpoint WebSocket nativo (compatible con @stomp/stompjs en Angular 21 y proxy Nginx /api/)
        registry.addEndpoint("/api/ws-rednorte", "/ws-rednorte")
                .setAllowedOriginPatterns("*");

        // Endpoint con fallback SockJS
        registry.addEndpoint("/api/ws-rednorte-sockjs", "/ws-rednorte-sockjs")
                .setAllowedOriginPatterns("*")
                .withSockJS();
    }
}

