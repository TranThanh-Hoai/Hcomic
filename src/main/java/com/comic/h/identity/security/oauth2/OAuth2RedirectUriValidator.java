package com.comic.h.identity.security.oauth2;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.comic.h.common.exception.BadRequestException;

@Component
public class OAuth2RedirectUriValidator {

    private final List<URI> authorizedRedirectUris;
    private final String defaultRedirectUri;

    public OAuth2RedirectUriValidator(
            @Value("${app.oauth2.authorized-redirect-uri:http://localhost:3000/oauth2/redirect}") String defaultRedirectUri,
            @Value("${app.oauth2.authorized-redirect-uris:${app.oauth2.authorized-redirect-uri:http://localhost:3000/oauth2/redirect}}") String authorizedRedirectUrisRaw) {
        this.defaultRedirectUri = defaultRedirectUri;
        List<URI> parsed = Arrays.stream(authorizedRedirectUrisRaw.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(URI::create)
                .toList();
        if (parsed.isEmpty()) {
            this.authorizedRedirectUris = List.of(URI.create(defaultRedirectUri));
        } else {
            this.authorizedRedirectUris = parsed;
        }
    }

    public String getDefaultRedirectUri() {
        return defaultRedirectUri;
    }

    public boolean isAuthorized(String redirectUri) {
        if (!StringUtils.hasText(redirectUri)) {
            return false;
        }
        URI clientRedirectUri;
        try {
            clientRedirectUri = URI.create(redirectUri.trim());
        } catch (IllegalArgumentException ex) {
            return false;
        }

        if (!StringUtils.hasText(clientRedirectUri.getScheme())
                || !StringUtils.hasText(clientRedirectUri.getHost())) {
            return false;
        }

        return authorizedRedirectUris.stream().anyMatch(authorizedUri ->
                authorizedUri.getScheme().equalsIgnoreCase(clientRedirectUri.getScheme())
                        && authorizedUri.getHost().equalsIgnoreCase(clientRedirectUri.getHost())
                        && effectivePort(authorizedUri) == effectivePort(clientRedirectUri));
    }

    public String validateOrThrow(String redirectUri) {
        if (!isAuthorized(redirectUri)) {
            throw new BadRequestException("Unauthorized redirect_uri: " + redirectUri);
        }
        return redirectUri.trim();
    }

    private static int effectivePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        if ("https".equalsIgnoreCase(uri.getScheme())) {
            return 443;
        }
        if ("http".equalsIgnoreCase(uri.getScheme())) {
            return 80;
        }
        return -1;
    }
}
