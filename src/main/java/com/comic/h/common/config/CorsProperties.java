package com.comic.h.common.config;

import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Resolves configured CORS and WebSocket allowed origins from {@code app.cors.allowed-origins}.
 */
@Component
public class CorsProperties {

    private static final String DEFAULT_ORIGIN = "http://localhost:3000";

    private final List<String> allowedOrigins;

    public CorsProperties(@Value("${app.cors.allowed-origins:" + DEFAULT_ORIGIN + "}") String allowedOriginsRaw) {
        List<String> parsed = Arrays.stream(allowedOriginsRaw.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
        if (parsed.contains("*")) {
            throw new IllegalArgumentException(
                    "Wildcard '*' is not allowed in app.cors.allowed-origins when credentials are enabled");
        }
        this.allowedOrigins = parsed.isEmpty() ? List.of(DEFAULT_ORIGIN) : parsed;
    }

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public String[] getAllowedOriginsArray() {
        return allowedOrigins.toArray(String[]::new);
    }
}
