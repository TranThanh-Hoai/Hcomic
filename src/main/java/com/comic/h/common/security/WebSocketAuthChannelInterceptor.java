package com.comic.h.common.security;

import java.security.Principal;
import java.util.List;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Enforces JWT authentication and topic authorization on inbound STOMP frames.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WebSocketAuthChannelInterceptor implements ChannelInterceptor {

    private static final List<String> PUBLIC_TOPIC_PATTERNS = List.of(
            "/topic/comics/*/comments",
            "/topic/chapters/*/comments"
    );

    private final AntPathMatcher pathMatcher = new AntPathMatcher();
    private final JwtTokenProvider tokenProvider;
    private final UserDetailsService userDetailsService;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command)) {
            handleConnect(message, accessor);
        } else if (StompCommand.SUBSCRIBE.equals(command)) {
            handleSubscribe(message, accessor);
        } else if (StompCommand.SEND.equals(command)) {
            handleSend(message, accessor);
        }

        return message;
    }

    private void handleConnect(Message<?> message, StompHeaderAccessor accessor) {
        String bearerToken = accessor.getFirstNativeHeader("Authorization");
        if (bearerToken == null) {
            return;
        }

        if (!StringUtils.hasText(bearerToken) || !bearerToken.startsWith("Bearer ")) {
            log.warn("Malformed Authorization header received in WebSocket CONNECT frame");
            throw new MessageDeliveryException(message, "Invalid Authorization header");
        }

        String token = bearerToken.substring(7);
        if (!StringUtils.hasText(token) || !tokenProvider.validateToken(token)) {
            log.warn("Invalid JWT token received in WebSocket CONNECT frame");
            throw new MessageDeliveryException(message, "Invalid or expired JWT token");
        }

        String username = tokenProvider.getUsername(token);
        UserDetails userDetails;
        try {
            userDetails = userDetailsService.loadUserByUsername(username);
        } catch (UsernameNotFoundException ex) {
            log.warn("User not found for WebSocket CONNECT frame: {}", username);
            throw new MessageDeliveryException(message, "User not found");
        }

        if (!userDetails.isAccountNonLocked() || !userDetails.isEnabled()) {
            log.warn("Banned or disabled user attempted WebSocket CONNECT: {}", username);
            throw new MessageDeliveryException(message, "User account is banned or disabled");
        }

        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                userDetails,
                null,
                userDetails.getAuthorities()
        );
        accessor.setUser(authentication);
        log.debug("WebSocket STOMP connected user: {}", username);
    }

    private void handleSubscribe(Message<?> message, StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (isPublicTopic(destination)) {
            return;
        }
        if (!isAuthenticated(accessor.getUser())) {
            log.warn("Unauthenticated SUBSCRIBE attempt to protected destination: {}", destination);
            throw new MessageDeliveryException(message, "Authentication required to subscribe to " + destination);
        }
    }

    private void handleSend(Message<?> message, StompHeaderAccessor accessor) {
        if (!isAuthenticated(accessor.getUser())) {
            log.warn("Unauthenticated SEND attempt to destination: {}", accessor.getDestination());
            throw new MessageDeliveryException(message, "Authentication required to send messages");
        }
    }

    private boolean isPublicTopic(String destination) {
        if (!StringUtils.hasText(destination)) {
            return false;
        }
        return PUBLIC_TOPIC_PATTERNS.stream()
                .anyMatch(pattern -> pathMatcher.match(pattern, destination));
    }

    private boolean isAuthenticated(Principal principal) {
        if (principal instanceof Authentication authentication) {
            return authentication.isAuthenticated();
        }
        return principal != null;
    }
}
