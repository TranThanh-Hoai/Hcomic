package com.comic.h.identity.security.oauth2;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@Component
@Slf4j
public class HttpCookieOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    public static final String OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME = "oauth2_auth_request";
    public static final String REDIRECT_URI_PARAM_COOKIE_NAME = "redirect_uri";
    static final String REDIS_KEY_PREFIX = "oauth2:auth_request:";
    private static final int COOKIE_EXPIRE_SECONDS = 180;
    private static final Duration AUTH_REQUEST_TTL = Duration.ofSeconds(COOKIE_EXPIRE_SECONDS);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final OAuth2RedirectUriValidator redirectUriValidator;

    @Autowired
    public HttpCookieOAuth2AuthorizationRequestRepository(StringRedisTemplate redisTemplate,
                                                          OAuth2RedirectUriValidator redirectUriValidator) {
        this(redisTemplate, JsonMapper.builder().build(), redirectUriValidator);
    }

    HttpCookieOAuth2AuthorizationRequestRepository(StringRedisTemplate redisTemplate) {
        this(redisTemplate, JsonMapper.builder().build());
    }

    HttpCookieOAuth2AuthorizationRequestRepository(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this(redisTemplate, objectMapper, new OAuth2RedirectUriValidator(
                "http://localhost:3000/oauth2/redirect",
                "http://localhost:3000/oauth2/redirect"));
    }

    HttpCookieOAuth2AuthorizationRequestRepository(StringRedisTemplate redisTemplate,
                                                   ObjectMapper objectMapper,
                                                   OAuth2RedirectUriValidator redirectUriValidator) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.redirectUriValidator = redirectUriValidator;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return extractValidToken(request)
                .map(token -> redisTemplate.opsForValue().get(buildRedisKey(token)))
                .map(this::deserialize)
                .orElse(null);
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest,
                                         HttpServletRequest request,
                                         HttpServletResponse response) {
        if (authorizationRequest == null) {
            removeAuthorizationRequestCookies(request, response);
            return;
        }

        deleteExistingRedisEntry(request);

        String token = UUID.randomUUID().toString();
        String serializedPayload = serialize(authorizationRequest);
        redisTemplate.opsForValue().set(buildRedisKey(token), serializedPayload, AUTH_REQUEST_TTL);

        CookieUtils.addCookie(request, response, OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME,
                token, COOKIE_EXPIRE_SECONDS);

        String redirectUriAfterLogin = request.getParameter(REDIRECT_URI_PARAM_COOKIE_NAME);
        if (StringUtils.hasText(redirectUriAfterLogin)) {
            String validatedRedirectUri = redirectUriValidator.validateOrThrow(redirectUriAfterLogin);
            CookieUtils.addCookie(request, response, REDIRECT_URI_PARAM_COOKIE_NAME,
                    validatedRedirectUri, COOKIE_EXPIRE_SECONDS);
        }
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request, HttpServletResponse response) {
        OAuth2AuthorizationRequest originalRequest = extractValidToken(request)
                .map(token -> redisTemplate.opsForValue().getAndDelete(buildRedisKey(token)))
                .map(this::deserialize)
                .orElse(null);
        clearCookiesOnly(request, response);
        return originalRequest;
    }

    public void removeAuthorizationRequestCookies(HttpServletRequest request, HttpServletResponse response) {
        deleteExistingRedisEntry(request);
        clearCookiesOnly(request, response);
    }

    private void clearCookiesOnly(HttpServletRequest request, HttpServletResponse response) {
        CookieUtils.deleteCookie(request, response, OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME);
        CookieUtils.deleteCookie(request, response, REDIRECT_URI_PARAM_COOKIE_NAME);
    }

    private void deleteExistingRedisEntry(HttpServletRequest request) {
        extractValidToken(request).ifPresent(token -> {
            try {
                redisTemplate.delete(buildRedisKey(token));
            } catch (RuntimeException ex) {
                log.warn("Failed to delete OAuth2 authorization request state from Redis: {}", ex.getMessage());
            }
        });
    }

    private java.util.Optional<String> extractValidToken(HttpServletRequest request) {
        return CookieUtils.getCookie(request, OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME)
                .map(Cookie::getValue)
                .filter(HttpCookieOAuth2AuthorizationRequestRepository::isValidToken);
    }

    private static boolean isValidToken(String token) {
        if (!StringUtils.hasText(token) || token.length() > 64) {
            return false;
        }
        try {
            UUID.fromString(token);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static String buildRedisKey(String token) {
        return REDIS_KEY_PREFIX + token;
    }

    private String serialize(OAuth2AuthorizationRequest authorizationRequest) {
        OAuth2AuthorizationRequestPayload payload = new OAuth2AuthorizationRequestPayload(
                authorizationRequest.getAuthorizationUri(),
                authorizationRequest.getClientId(),
                authorizationRequest.getRedirectUri(),
                authorizationRequest.getScopes(),
                authorizationRequest.getState(),
                authorizationRequest.getAdditionalParameters(),
                authorizationRequest.getAuthorizationRequestUri(),
                authorizationRequest.getAttributes()
        );
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize OAuth2AuthorizationRequest", ex);
        }
    }

    private OAuth2AuthorizationRequest deserialize(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            OAuth2AuthorizationRequestPayload payload =
                    objectMapper.readValue(json, OAuth2AuthorizationRequestPayload.class);
            OAuth2AuthorizationRequest.Builder builder = OAuth2AuthorizationRequest.authorizationCode()
                    .authorizationUri(payload.authorizationUri())
                    .clientId(payload.clientId())
                    .redirectUri(payload.redirectUri())
                    .state(payload.state());

            if (payload.scopes() != null) {
                builder.scopes(payload.scopes());
            }
            if (payload.additionalParameters() != null) {
                builder.additionalParameters(payload.additionalParameters());
            }
            if (payload.attributes() != null) {
                builder.attributes(payload.attributes());
            }
            if (StringUtils.hasText(payload.authorizationRequestUri())) {
                builder.authorizationRequestUri(payload.authorizationRequestUri());
            }
            return builder.build();
        } catch (JacksonException | IllegalArgumentException ex) {
            log.warn("Failed to deserialize OAuth2AuthorizationRequest from Redis: {}", ex.getMessage());
            return null;
        }
    }

    record OAuth2AuthorizationRequestPayload(
            String authorizationUri,
            String clientId,
            String redirectUri,
            Set<String> scopes,
            String state,
            Map<String, Object> additionalParameters,
            String authorizationRequestUri,
            Map<String, Object> attributes
    ) {
    }
}
