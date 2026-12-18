package com.upifraud.detector.config;

import com.upifraud.detector.security.SecurityProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * STOMP over WebSocket at /ws.
 *   /topic/alerts         new alerts (pushed by AlertPublisher)
 *   /topic/alert-updates  status changes by analysts (so every open dashboard updates live)
 *
 * The in-memory simple broker is enough for one detector instance. With
 * several instances behind a load balancer, each would only reach its own
 * clients; the fix is a broker relay (RabbitMQ / ActiveMQ via
 * enableStompBrokerRelay) or fanning out from the fraud-alerts Kafka topic.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final JwtDecoder jwtDecoder;
    private final JwtAuthenticationConverter jwtConverter;
    private final SecurityProperties security;

    public WebSocketConfig(JwtDecoder jwtDecoder, JwtAuthenticationConverter jwtConverter, SecurityProperties security) {
        this.jwtDecoder = jwtDecoder;
        this.jwtConverter = jwtConverter;
        this.security = security;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns(security.allowedOrigins().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    /** Authenticates the STOMP CONNECT frame with the same JWT the REST API uses. */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null) {
                    return message;
                }
                if (StompCommand.CONNECT.equals(accessor.getCommand())) {
                    String header = accessor.getFirstNativeHeader("Authorization");
                    if (header == null || !header.startsWith("Bearer ")) {
                        throw new MessageDeliveryException("Missing bearer token");
                    }
                    try {
                        accessor.setUser(jwtConverter.convert(jwtDecoder.decode(header.substring(7))));
                    } catch (JwtException e) {
                        throw new MessageDeliveryException("Invalid token");
                    }
                } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand()) && accessor.getUser() == null) {
                    throw new MessageDeliveryException("Not authenticated");
                }
                return message;
            }
        });
    }
}
