package com.linkride.backend.config;

import com.linkride.backend.account.AccountStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

import java.security.Principal;
import java.util.Map;

/**
 * Live-tracking realtime transport (§11 of backend/docs/phase-7-live-trip-management.md):
 * Spring STOMP over WebSocket, used <em>only</em> for its unicast
 * {@code SimpUserRegistry}/{@code convertAndSendToUser} capability (ADR-1) — no topic
 * destinations, and clients may subscribe to one fixed personal queue and send nothing. That rule
 * is enforced on the inbound channel: the broker matches wildcards, so without it a subscription to
 * {@code /queue/**} receives every user's updates. In-process {@code SimpleBroker}, V1 (§16) — the migration to a broker relay for
 * horizontal scale-out is a config-only change here, precisely because STOMP was kept instead of
 * a hand-rolled session registry.
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class TrackingWebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final String OWN_QUEUE = "/user/queue/ride-progress";

    private final JwtService jwtService;
    private final AccountStatus accountStatus;

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // No SockJS fallback -- §2 non-goals: no browser client to support, only native mobile.
        registry.addEndpoint("/ws/tracking")
                .addInterceptors(new StompHandshakeInterceptor(jwtService, accountStatus))
                .setHandshakeHandler(new PrincipalHandshakeHandler());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // Clients subscribe to /user/queue/ride-progress; convertAndSendToUser strips the
        // /user/{sessionId} prefix before handing off to the broker, so the broker itself only
        // ever sees /queue/... destinations (§11.2 step 5, §11.3).
        registry.enableSimpleBroker("/queue");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor stomp = StompHeaderAccessor.wrap(message);
                StompCommand command = stomp.getCommand();
                boolean otherSubscription = command == StompCommand.SUBSCRIBE
                        && !OWN_QUEUE.equals(stomp.getDestination());
                if (otherSubscription || command == StompCommand.SEND) {
                    throw new IllegalArgumentException("Only " + OWN_QUEUE + " can be subscribed to");
                }
                return message;
            }
        });
    }

    /**
     * Reads the user UUID {@link StompHandshakeInterceptor} resolved during
     * {@code beforeHandshake} and turns it into the STOMP session's {@link Principal} — the
     * propagation step §11.2 calls "Spring's handshake-to-STOMP-session principal propagation."
     */
    private static class PrincipalHandshakeHandler extends DefaultHandshakeHandler {
        @Override
        protected Principal determineUser(
                ServerHttpRequest request, WebSocketHandler wsHandler, Map<String, Object> attributes) {
            Object userId = attributes.get(StompHandshakeInterceptor.PRINCIPAL_ATTRIBUTE);
            if (userId == null) {
                return null;
            }
            String userIdString = userId.toString();
            return () -> userIdString;
        }
    }
}
