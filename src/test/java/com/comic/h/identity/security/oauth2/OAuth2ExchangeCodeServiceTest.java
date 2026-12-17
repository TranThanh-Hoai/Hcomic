package com.comic.h.identity.security.oauth2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import com.comic.h.common.exception.BadRequestException;
import com.comic.h.identity.dto.response.AuthResponse;
import com.comic.h.identity.enums.Role;

@ExtendWith(MockitoExtension.class)
class OAuth2ExchangeCodeServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private OAuth2ExchangeCodeService service;

    @BeforeEach
    void setUp() {
        service = new OAuth2ExchangeCodeService(redisTemplate);
    }

    @Test
    void createAndExchangeCode_storesWithTtlAndConsumesOnce() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        AuthResponse expected = AuthResponse.builder()
                .message("Welcome! alice")
                .accessToken("jwt-access-token")
                .refreshToken("refresh-token-123")
                .tokenType("Bearer")
                .username("alice")
                .userRole(Role.USER)
                .build();

        String code = service.createCode(expected);
        assertThat(UUID.fromString(code)).isNotNull();

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(
                eq(OAuth2ExchangeCodeService.REDIS_KEY_PREFIX + code),
                payloadCaptor.capture(),
                eq(Duration.ofSeconds(60)));

        when(valueOperations.getAndDelete(OAuth2ExchangeCodeService.REDIS_KEY_PREFIX + code))
                .thenReturn(payloadCaptor.getValue())
                .thenReturn(null);

        AuthResponse actual = service.exchangeCode(code);
        assertThat(actual).isEqualTo(expected);

        assertThatThrownBy(() -> service.exchangeCode(code))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid or expired OAuth2 exchange code");
    }

    @Test
    void exchangeCode_rejectsNonUuidWithoutHittingRedis() {
        assertThatThrownBy(() -> service.exchangeCode("not-a-uuid"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.exchangeCode("  "))
                .isInstanceOf(BadRequestException.class);

        verifyNoInteractions(redisTemplate);
    }
}
