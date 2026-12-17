package com.comic.h.common.security;

import java.io.IOException;
import java.time.Duration;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimitingFilter extends OncePerRequestFilter {

    static final int AUTH_LIMIT_PER_MINUTE = 10;
    static final int UPLOAD_LIMIT_PER_MINUTE = 20;
    static final Duration WINDOW_DURATION = Duration.ofMinutes(1);
    private static final String KEY_PREFIX = "rate_limit:";

    private final StringRedisTemplate redisTemplate;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        RateLimitRule rule = resolveRule(request);
        if (rule == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String clientIp = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
        String key = KEY_PREFIX + rule.bucket() + ":" + clientIp;

        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, WINDOW_DURATION);
            }
            if (count != null && count > rule.maxRequests()) {
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setHeader("Retry-After", String.valueOf(WINDOW_DURATION.toSeconds()));
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(
                        "{\"status\":429,\"error\":\"Too Many Requests\",\"message\":\"Too many requests. Please try again later.\"}");
                return;
            }
        } catch (Exception ex) {
            log.warn("Rate limiter Redis error for key '{}', allowing request through: {}", key, ex.getMessage());
        }

        filterChain.doFilter(request, response);
    }

    private RateLimitRule resolveRule(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();

        if (HttpMethod.POST.matches(method)
                && ("/api/auth/login".equals(path)
                        || "/api/auth/register".equals(path)
                        || "/api/auth/refresh".equals(path))) {
            return new RateLimitRule("auth", AUTH_LIMIT_PER_MINUTE);
        }

        if (isImageUploadRequest(method, path)) {
            return new RateLimitRule("upload", UPLOAD_LIMIT_PER_MINUTE);
        }

        return null;
    }

    private boolean isImageUploadRequest(String method, String path) {
        if (HttpMethod.POST.matches(method) && "/api/comics".equals(path)) {
            return true;
        }
        if (HttpMethod.PUT.matches(method) && path.startsWith("/api/comics/")) {
            return true;
        }
        if (HttpMethod.POST.matches(method)
                && path.startsWith("/api/chapters/")
                && (path.endsWith("/images") || path.endsWith("/images/batch"))) {
            return true;
        }
        return false;
    }

    private record RateLimitRule(String bucket, int maxRequests) {
    }
}
