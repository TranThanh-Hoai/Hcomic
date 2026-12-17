package com.comic.h.identity.security.oauth2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.comic.h.common.exception.BadRequestException;

class OAuth2RedirectUriValidatorTest {

    private final OAuth2RedirectUriValidator validator = new OAuth2RedirectUriValidator(
            "http://localhost:3000/oauth2/redirect",
            "http://localhost:3000/oauth2/redirect, https://app.hcomic.com/auth/callback");

    @Test
    void isAuthorized_acceptsMatchingSchemeHostPort() {
        assertThat(validator.isAuthorized("http://localhost:3000/oauth2/redirect")).isTrue();
        assertThat(validator.isAuthorized("http://LOCALHOST:3000/another-path")).isTrue();
        assertThat(validator.isAuthorized("https://app.hcomic.com:443/auth/callback")).isTrue();
    }

    @Test
    void isAuthorized_rejectsUnauthorizedOrMalformedUris() {
        assertThat(validator.isAuthorized("https://evil.com/oauth2/redirect")).isFalse();
        assertThat(validator.isAuthorized("http://localhost:3001/oauth2/redirect")).isFalse();
        assertThat(validator.isAuthorized("https://localhost:3000/oauth2/redirect")).isFalse();
        assertThat(validator.isAuthorized("http://localhost:3000.evil.com/cb")).isFalse();
        assertThat(validator.isAuthorized("/relative/path")).isFalse();
        assertThat(validator.isAuthorized("not a valid uri")).isFalse();
        assertThat(validator.isAuthorized(" ")).isFalse();
        assertThat(validator.isAuthorized(null)).isFalse();
    }

    @Test
    void validateOrThrow_throwsBadRequestForUnauthorizedUri() {
        assertThatThrownBy(() -> validator.validateOrThrow("https://evil.com/steal"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unauthorized redirect_uri");
    }
}
