package com.comic.h.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;

@ExtendWith(MockitoExtension.class)
class WebSocketAuthChannelInterceptorTest {

    @Mock
    private JwtTokenProvider tokenProvider;

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private MessageChannel channel;

    private WebSocketAuthChannelInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new WebSocketAuthChannelInterceptor(tokenProvider, userDetailsService);
    }

    @Test
    @DisplayName("CONNECT without Authorization header succeeds as anonymous")
    void connectWithoutAuthHeaderSucceeds() {
        Message<byte[]> message = createFrame(StompCommand.CONNECT, null, null, null);
        Message<?> result = interceptor.preSend(message, channel);
        assertThat(result).isNotNull();
    }

    @Test
    @DisplayName("CONNECT with valid JWT and active user sets authentication principal")
    void connectWithValidJwtSetsPrincipal() {
        UserDetails user = new User("alice", "pass", true, true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        when(tokenProvider.validateToken("valid-jwt")).thenReturn(true);
        when(tokenProvider.getUsername("valid-jwt")).thenReturn("alice");
        when(userDetailsService.loadUserByUsername("alice")).thenReturn(user);

        Message<byte[]> message = createFrame(StompCommand.CONNECT, "Bearer valid-jwt", null, null);
        Message<?> result = interceptor.preSend(message, channel);

        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(result);
        assertThat(accessor.getUser()).isNotNull();
        assertThat(accessor.getUser().getName()).isEqualTo("alice");
    }

    @Test
    @DisplayName("CONNECT with malformed Authorization header throws MessageDeliveryException")
    void connectWithMalformedAuthHeaderThrows() {
        Message<byte[]> message = createFrame(StompCommand.CONNECT, "Basic abc", null, null);

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(MessageDeliveryException.class)
                .hasMessageContaining("Invalid Authorization header");
    }

    @Test
    @DisplayName("CONNECT with invalid JWT throws MessageDeliveryException")
    void connectWithInvalidJwtThrows() {
        when(tokenProvider.validateToken("bad-jwt")).thenReturn(false);
        Message<byte[]> message = createFrame(StompCommand.CONNECT, "Bearer bad-jwt", null, null);

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(MessageDeliveryException.class)
                .hasMessageContaining("Invalid or expired JWT token");
    }

    @Test
    @DisplayName("CONNECT with banned user throws MessageDeliveryException")
    void connectWithBannedUserThrows() {
        UserDetails bannedUser = new User("banned", "pass", true, true, true, false,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        when(tokenProvider.validateToken("valid-jwt")).thenReturn(true);
        when(tokenProvider.getUsername("valid-jwt")).thenReturn("banned");
        when(userDetailsService.loadUserByUsername("banned")).thenReturn(bannedUser);

        Message<byte[]> message = createFrame(StompCommand.CONNECT, "Bearer valid-jwt", null, null);

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(MessageDeliveryException.class)
                .hasMessageContaining("banned or disabled");
    }

    @Test
    @DisplayName("SUBSCRIBE to public comment topics succeeds without authentication")
    void subscribePublicTopicsWithoutAuthSucceeds() {
        Message<byte[]> comicTopic = createFrame(StompCommand.SUBSCRIBE, null, "/topic/comics/42/comments", null);
        Message<byte[]> chapterTopic = createFrame(StompCommand.SUBSCRIBE, null, "/topic/chapters/99/comments", null);

        assertThat(interceptor.preSend(comicTopic, channel)).isNotNull();
        assertThat(interceptor.preSend(chapterTopic, channel)).isNotNull();
    }

    @Test
    @DisplayName("SUBSCRIBE to protected topic without authentication throws MessageDeliveryException")
    void subscribeProtectedTopicWithoutAuthThrows() {
        Message<byte[]> message = createFrame(StompCommand.SUBSCRIBE, null, "/user/queue/notifications", null);

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(MessageDeliveryException.class)
                .hasMessageContaining("Authentication required");
    }

    @Test
    @DisplayName("SUBSCRIBE to protected topic with authentication succeeds")
    void subscribeProtectedTopicWithAuthSucceeds() {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "alice", null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        Message<byte[]> message = createFrame(StompCommand.SUBSCRIBE, null, "/user/queue/notifications", auth);

        assertThat(interceptor.preSend(message, channel)).isNotNull();
    }

    @Test
    @DisplayName("SEND without authentication throws MessageDeliveryException")
    void sendWithoutAuthThrows() {
        Message<byte[]> message = createFrame(StompCommand.SEND, null, "/app/comments", null);

        assertThatThrownBy(() -> interceptor.preSend(message, channel))
                .isInstanceOf(MessageDeliveryException.class)
                .hasMessageContaining("Authentication required");
    }

    @Test
    @DisplayName("SEND with authentication succeeds")
    void sendWithAuthSucceeds() {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "alice", null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        Message<byte[]> message = createFrame(StompCommand.SEND, null, "/app/comments", auth);

        assertThat(interceptor.preSend(message, channel)).isNotNull();
    }

    private Message<byte[]> createFrame(
            StompCommand command,
            String authHeader,
            String destination,
            UsernamePasswordAuthenticationToken user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setLeaveMutable(true);
        if (authHeader != null) {
            accessor.setNativeHeader("Authorization", authHeader);
        }
        if (destination != null) {
            accessor.setDestination(destination);
        }
        if (user != null) {
            accessor.setUser(user);
        }
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
