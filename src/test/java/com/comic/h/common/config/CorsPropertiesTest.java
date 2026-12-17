package com.comic.h.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CorsPropertiesTest {

    @Test
    @DisplayName("Parses comma-separated origins and trims whitespace")
    void parsesCommaSeparatedOrigins() {
        CorsProperties props = new CorsProperties(" http://localhost:3000 , https://hcomic.app ");
        assertThat(props.getAllowedOrigins()).containsExactly("http://localhost:3000", "https://hcomic.app");
        assertThat(props.getAllowedOriginsArray()).containsExactly("http://localhost:3000", "https://hcomic.app");
    }

    @Test
    @DisplayName("Falls back to localhost:3000 when configured value is blank")
    void fallsBackWhenBlank() {
        CorsProperties props = new CorsProperties(" , ");
        assertThat(props.getAllowedOrigins()).containsExactly("http://localhost:3000");
    }

    @Test
    @DisplayName("Rejects wildcard '*' origin")
    void rejectsWildcardOrigin() {
        assertThatThrownBy(() -> new CorsProperties("*"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Wildcard '*'");
    }
}
