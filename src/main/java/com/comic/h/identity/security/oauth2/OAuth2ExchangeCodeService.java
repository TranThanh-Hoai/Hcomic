package com.comic.h.identity.security.oauth2;

import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.comic.h.common.exception.BadRequestException;
import com.comic.h.identity.dto.response.AuthResponse;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@Service
public class OAuth2ExchangeCodeService {

    static final String REDIS_KEY_PREFIX = "oauth2:exchange_code:";
    private static final Duration CODE_TTL = Duration.ofSeconds(60);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    @Autowired
    public OAuth2ExchangeCodeService(StringRedisTemplate redisTemplate) {
        this(redisTemplate, JsonMapper.builder().build());
    }

    OAuth2ExchangeCodeService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public String createCode(AuthResponse authResponse) {
        if (authResponse == null) {
            throw new IllegalArgumentException("authResponse must not be null");
        }
        String code = UUID.randomUUID().toString();
        try {
            String payload = objectMapper.writeValueAsString(authResponse);
            redisTemplate.opsForValue().set(buildRedisKey(code), payload, CODE_TTL);
            return code;
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize OAuth2 exchange payload", ex);
        }
    }

    public AuthResponse exchangeCode(String code) {
        if (!isValidCode(code)) {
            throw new BadRequestException("Invalid or expired OAuth2 exchange code");
        }
        String payload = redisTemplate.opsForValue().getAndDelete(buildRedisKey(code.trim()));
        if (!StringUtils.hasText(payload)) {
            throw new BadRequestException("Invalid or expired OAuth2 exchange code");
        }
        try {
            return objectMapper.readValue(payload, AuthResponse.class);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to deserialize OAuth2 exchange payload", ex);
        }
    }

    private static boolean isValidCode(String code) {
        if (!StringUtils.hasText(code) || code.trim().length() > 64) {
            return false;
        }
        try {
            UUID.fromString(code.trim());
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static String buildRedisKey(String code) {
        return REDIS_KEY_PREFIX + code;
    }
}
