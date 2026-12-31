package com.comic.h.common.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(MockitoExtension.class)
class RateLimitingFilterTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private RateLimitingFilter filter;

    @BeforeEach
    void setUp() {
        filter = new RateLimitingFilter(redisTemplate);
    }

    @Test
    @DisplayName("Should allow auth request within rate limit")
    void doFilter_AuthWithinLimit_AllowsRequest() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment("rate_limit:auth:127.0.0.1")).thenReturn(1L);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
        verify(redisTemplate).expire("rate_limit:auth:127.0.0.1", RateLimitingFilter.WINDOW_DURATION);
    }

    @Test
    @DisplayName("Should return 429 Too Many Requests when auth limit exceeded")
    void doFilter_AuthExceedsLimit_Returns429() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment("rate_limit:auth:127.0.0.1"))
                .thenReturn((long) RateLimitingFilter.AUTH_LIMIT_PER_MINUTE + 1);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(429, response.getStatus());
        assertEquals("60", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("Too Many Requests"));
        assertNull(chain.getRequest());
    }

    @Test
    @DisplayName("Should return 429 Too Many Requests when image upload limit exceeded")
    void doFilter_UploadExceedsLimit_Returns429() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment("rate_limit:upload:10.0.0.5"))
                .thenReturn((long) RateLimitingFilter.UPLOAD_LIMIT_PER_MINUTE + 1);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/chapters/42/images/batch");
        request.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(429, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    @DisplayName("Should skip rate limiting for non-limited endpoints")
    void doFilter_PublicGetEndpoint_SkipsRateLimit() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/comics");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
        verifyNoInteractions(redisTemplate);
    }

    @Test
    @DisplayName("Should fail open when Redis throws an exception")
    void doFilter_RedisFailure_FailsOpen() throws Exception {
        when(redisTemplate.opsForValue()).thenThrow(new RuntimeException("Redis down"));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/register");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }
}
