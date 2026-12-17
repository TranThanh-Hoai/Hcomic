package com.comic.h.common.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class JwtTokenProviderTest {

    private JwtTokenProvider jwtTokenProvider;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider();
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtSecret",
                "test-secret-key-that-is-at-least-32-bytes-long-123456");
        ReflectionTestUtils.setField(jwtTokenProvider, "jwtExpirationDate", 60000L);
    }

    @Test
    @DisplayName("Should return true for a valid JWT token")
    void validateToken_ValidToken_ReturnsTrue() {
        String token = jwtTokenProvider.generateTokenFromUsername("alice");
        assertTrue(jwtTokenProvider.validateToken(token));
        assertEquals("alice", jwtTokenProvider.getUsername(token));
    }

    @Test
    @DisplayName("Should return false instead of throwing SecurityException for tampered signature")
    void validateToken_TamperedSignature_ReturnsFalse() {
        String token = jwtTokenProvider.generateTokenFromUsername("alice");
        String[] parts = token.split("\\.");
        assertEquals(3, parts.length);

        char firstChar = parts[2].charAt(0);
        char flipped = (firstChar == 'a') ? 'b' : 'a';
        String tamperedToken = parts[0] + "." + parts[1] + "." + flipped + parts[2].substring(1);

        assertFalse(jwtTokenProvider.validateToken(tamperedToken));
    }

    @Test
    @DisplayName("Should return false for token signed with different secret")
    void validateToken_WrongSecret_ReturnsFalse() {
        JwtTokenProvider otherProvider = new JwtTokenProvider();
        ReflectionTestUtils.setField(otherProvider, "jwtSecret",
                "another-completely-different-secret-key-at-least-32-bytes");
        ReflectionTestUtils.setField(otherProvider, "jwtExpirationDate", 60000L);

        String foreignToken = otherProvider.generateTokenFromUsername("alice");
        assertFalse(jwtTokenProvider.validateToken(foreignToken));
    }
}
