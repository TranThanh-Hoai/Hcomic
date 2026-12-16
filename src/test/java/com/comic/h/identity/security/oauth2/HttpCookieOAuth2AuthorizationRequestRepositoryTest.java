package com.comic.h.identity.security.oauth2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.HttpCookie;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import jakarta.servlet.http.Cookie;

@ExtendWith(MockitoExtension.class)
class HttpCookieOAuth2AuthorizationRequestRepositoryTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private Map<String, String> inMemoryRedis;
    private HttpCookieOAuth2AuthorizationRequestRepository repository;

    @BeforeEach
    void setUp() {
        inMemoryRedis = new ConcurrentHashMap<>();
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        lenient().doAnswer(invocation -> {
            String key = invocation.getArgument(0);
            String value = invocation.getArgument(1);
            inMemoryRedis.put(key, value);
            return null;
        }).when(valueOperations).set(anyString(), anyString(), any(Duration.class));

        lenient().when(valueOperations.get(anyString())).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            return inMemoryRedis.get(key);
        });

        lenient().when(valueOperations.getAndDelete(anyString())).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            return inMemoryRedis.remove(key);
        });

        lenient().when(redisTemplate.delete(anyString())).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            return inMemoryRedis.remove(key) != null;
        });

        OAuth2RedirectUriValidator validator = new OAuth2RedirectUriValidator(
                "http://localhost:3000/oauth2/redirect",
                "http://localhost:3000/oauth2/redirect,https://app.example.com/oauth2/redirect");
        repository = new HttpCookieOAuth2AuthorizationRequestRepository(redisTemplate, validator);
    }

    @Test
    @DisplayName("Should store state in Redis with TTL 180s and issue opaque HttpOnly SameSite=Lax cookie")
    void testSaveAndLoadAuthorizationRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        OAuth2AuthorizationRequest authRequest = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("test-client-id")
                .redirectUri("http://localhost:8080/login/oauth2/code/google")
                .scopes(Set.of("profile", "email"))
                .state("sample-state-123")
                .additionalParameters(Map.of("access_type", "offline"))
                .attributes(Map.of("registration_id", "google"))
                .build();

        repository.saveAuthorizationRequest(authRequest, request, response);

        String setCookieHeader = findSetCookieHeader(
                response, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME);
        assertNotNull(setCookieHeader);
        assertTrue(setCookieHeader.contains("HttpOnly"));
        assertTrue(setCookieHeader.contains("SameSite=Lax"));
        assertTrue(setCookieHeader.contains("Max-Age=180"));
        assertTrue(setCookieHeader.contains("Path=/"));
        assertFalse(setCookieHeader.contains("Secure"));

        HttpCookie parsedCookie = HttpCookie.parse(setCookieHeader).get(0);
        String token = parsedCookie.getValue();
        assertNotNull(UUID.fromString(token));
        assertFalse(token.startsWith("rO0AB")); // No Java serialization magic bytes

        String expectedRedisKey = HttpCookieOAuth2AuthorizationRequestRepository.REDIS_KEY_PREFIX + token;
        verify(valueOperations).set(eq(expectedRedisKey), anyString(), eq(Duration.ofSeconds(180)));

        // Simulate incoming request with opaque token cookie
        request.setCookies(new Cookie(
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME, token));
        OAuth2AuthorizationRequest loadedRequest = repository.loadAuthorizationRequest(request);

        assertNotNull(loadedRequest);
        assertEquals("test-client-id", loadedRequest.getClientId());
        assertEquals("sample-state-123", loadedRequest.getState());
        assertEquals("https://accounts.google.com/o/oauth2/v2/auth", loadedRequest.getAuthorizationUri());
        assertEquals("http://localhost:8080/login/oauth2/code/google", loadedRequest.getRedirectUri());
        assertEquals(Set.of("profile", "email"), loadedRequest.getScopes());
        assertEquals("offline", loadedRequest.getAdditionalParameters().get("access_type"));
        assertEquals("google", loadedRequest.getAttributes().get("registration_id"));
        assertEquals(authRequest.getAuthorizationRequestUri(), loadedRequest.getAuthorizationRequestUri());
    }

    @Test
    @DisplayName("Should set Secure flag on cookies when request is HTTPS")
    void testSecureCookieOnHttpsRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSecure(true);
        request.setParameter(HttpCookieOAuth2AuthorizationRequestRepository.REDIRECT_URI_PARAM_COOKIE_NAME,
                "https://app.example.com/oauth2/redirect");
        MockHttpServletResponse response = new MockHttpServletResponse();

        OAuth2AuthorizationRequest authRequest = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("test-client-id")
                .redirectUri("https://api.example.com/login/oauth2/code/google")
                .state("state-https")
                .build();

        repository.saveAuthorizationRequest(authRequest, request, response);

        String authSetCookie = findSetCookieHeader(
                response, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME);
        String redirectSetCookie = findSetCookieHeader(
                response, HttpCookieOAuth2AuthorizationRequestRepository.REDIRECT_URI_PARAM_COOKIE_NAME);

        assertNotNull(authSetCookie);
        assertTrue(authSetCookie.contains("Secure"));
        assertTrue(authSetCookie.contains("HttpOnly"));
        assertTrue(authSetCookie.contains("SameSite=Lax"));

        assertNotNull(redirectSetCookie);
        assertTrue(redirectSetCookie.contains("Secure"));
        assertTrue(redirectSetCookie.contains("HttpOnly"));
        assertTrue(redirectSetCookie.contains("SameSite=Lax"));
    }

    @Test
    @DisplayName("Should reject malformed or Java-serialized cookie payload without hitting Redis")
    void testRejectMalformedOrSerializedCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        // Simulated Java ObjectOutputStream Base64 payload
        String maliciousPayload = "rO0ABXNyABFqYXZhLnV0aWwuSGFzaE1hcAUH2sHDFmDRAwACRgAKbG9hZEZhY3RvckkACXRocmVzaG9sZHhwP0AAAAAAAAx3CAAAABAAAAABdAABYXQAAWJ4";
        request.setCookies(new Cookie(
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME,
                maliciousPayload));

        OAuth2AuthorizationRequest loaded = repository.loadAuthorizationRequest(request);

        assertNull(loaded);
        verify(valueOperations, never()).get(anyString());
    }

    @Test
    @DisplayName("Should atomically consume Redis state and clear cookies on removeAuthorizationRequest")
    void testRemoveAuthorizationRequest() {
        MockHttpServletRequest saveRequest = new MockHttpServletRequest();
        MockHttpServletResponse saveResponse = new MockHttpServletResponse();

        OAuth2AuthorizationRequest authRequest = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("test-client-id")
                .redirectUri("http://localhost:8080/login/oauth2/code/google")
                .state("state-remove")
                .build();

        repository.saveAuthorizationRequest(authRequest, saveRequest, saveResponse);
        String token = HttpCookie.parse(findSetCookieHeader(
                saveResponse, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME))
                .get(0).getValue();

        MockHttpServletRequest callbackRequest = new MockHttpServletRequest();
        callbackRequest.setCookies(
                new Cookie(HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME, token),
                new Cookie(HttpCookieOAuth2AuthorizationRequestRepository.REDIRECT_URI_PARAM_COOKIE_NAME, "http://localhost:3000/oauth2/redirect"));
        MockHttpServletResponse callbackResponse = new MockHttpServletResponse();

        OAuth2AuthorizationRequest removed = repository.removeAuthorizationRequest(callbackRequest, callbackResponse);
        assertNotNull(removed);
        assertEquals("state-remove", removed.getState());
        assertTrue(inMemoryRedis.isEmpty());

        // Second attempt with same token must return null (one-time use)
        assertNull(repository.loadAuthorizationRequest(callbackRequest));

        String deletedAuthCookie = findSetCookieHeader(
                callbackResponse, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME);
        String deletedRedirectCookie = findSetCookieHeader(
                callbackResponse, HttpCookieOAuth2AuthorizationRequestRepository.REDIRECT_URI_PARAM_COOKIE_NAME);
        assertNotNull(deletedAuthCookie);
        assertTrue(deletedAuthCookie.contains("Max-Age=0"));
        assertNotNull(deletedRedirectCookie);
        assertTrue(deletedRedirectCookie.contains("Max-Age=0"));
    }

    @Test
    @DisplayName("Should clear Redis entry and cookies when saving null authorizationRequest")
    void testSaveNullRemovesAuthorizationRequest() {
        String existingToken = UUID.randomUUID().toString();
        inMemoryRedis.put(HttpCookieOAuth2AuthorizationRequestRepository.REDIS_KEY_PREFIX + existingToken, "{}");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME,
                existingToken));
        MockHttpServletResponse response = new MockHttpServletResponse();

        repository.saveAuthorizationRequest(null, request, response);

        assertFalse(inMemoryRedis.containsKey(HttpCookieOAuth2AuthorizationRequestRepository.REDIS_KEY_PREFIX + existingToken));
        String deletedCookie = findSetCookieHeader(
                response, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE_NAME);
        assertNotNull(deletedCookie);
        assertTrue(deletedCookie.contains("Max-Age=0"));
    }

    private String findSetCookieHeader(MockHttpServletResponse response, String cookieName) {
        List<String> headers = response.getHeaders(HttpHeaders.SET_COOKIE);
        return headers.stream()
                .filter(header -> header.startsWith(cookieName + "="))
                .findFirst()
                .orElse(null);
    }
}
