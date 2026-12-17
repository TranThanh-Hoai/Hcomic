package com.comic.h.identity.security.oauth2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

import com.comic.h.common.exception.BadRequestException;
import com.comic.h.common.security.JwtTokenProvider;
import com.comic.h.identity.dto.response.AuthResponse;
import com.comic.h.identity.entity.RefreshToken;
import com.comic.h.identity.entity.User;
import com.comic.h.identity.enums.Role;
import com.comic.h.identity.repository.UserRepository;
import com.comic.h.identity.service.RefreshTokenService;

import jakarta.servlet.http.Cookie;

@ExtendWith(MockitoExtension.class)
class OAuth2AuthenticationSuccessHandlerTest {

    @Mock
    private JwtTokenProvider jwtTokenProvider;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository;
    @Mock
    private OAuth2ExchangeCodeService exchangeCodeService;

    private OAuth2RedirectUriValidator redirectUriValidator;
    private OAuth2AuthenticationSuccessHandler handler;

    @BeforeEach
    void setUp() {
        redirectUriValidator = new OAuth2RedirectUriValidator(
                "http://localhost:3000/oauth2/redirect",
                "http://localhost:3000/oauth2/redirect");
        handler = new OAuth2AuthenticationSuccessHandler(
                jwtTokenProvider,
                refreshTokenService,
                userRepository,
                authorizationRequestRepository,
                redirectUriValidator,
                exchangeCodeService);
    }

    @Test
    void determineTargetUrl_rejectsUnauthorizedRedirectUri() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(
                HttpCookieOAuth2AuthorizationRequestRepository.REDIRECT_URI_PARAM_COOKIE_NAME,
                "https://evil.com/steal"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        Authentication authentication = mock(Authentication.class);

        assertThatThrownBy(() -> handler.determineTargetUrl(request, response, authentication))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Unauthorized redirect_uri");

        verifyNoInteractions(jwtTokenProvider, refreshTokenService, exchangeCodeService);
    }

    @Test
    void determineTargetUrl_redirectsWithOneTimeCodeAndNoTokensInUrl() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(
                HttpCookieOAuth2AuthorizationRequestRepository.REDIRECT_URI_PARAM_COOKIE_NAME,
                "http://localhost:3000/oauth2/redirect"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        User user = new User();
        user.setUsername("alice");
        user.setEmail("alice@example.com");
        user.setRole(Role.USER);

        OAuth2User oauth2User = new DefaultOAuth2User(
                java.util.List.of(),
                Map.of("email", "alice@example.com", "name", "Alice"),
                "email");
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(oauth2User);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(jwtTokenProvider.generateTokenFromUsername("alice")).thenReturn("secret-jwt");

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setToken("secret-refresh");
        when(refreshTokenService.createRefreshToken(user)).thenReturn(refreshToken);
        when(exchangeCodeService.createCode(any(AuthResponse.class))).thenReturn("one-time-code-uuid");

        String targetUrl = handler.determineTargetUrl(request, response, authentication);

        assertThat(targetUrl).isEqualTo("http://localhost:3000/oauth2/redirect?code=one-time-code-uuid");
        assertThat(targetUrl).doesNotContain("token=");
        assertThat(targetUrl).doesNotContain("refreshToken=");
        assertThat(targetUrl).doesNotContain("secret-jwt");
        assertThat(targetUrl).doesNotContain("secret-refresh");
    }

    @Test
    void onAuthenticationSuccess_redirectsWithErrorAndClearsCookiesForBannedOidcFallbackUser() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(
                HttpCookieOAuth2AuthorizationRequestRepository.REDIRECT_URI_PARAM_COOKIE_NAME,
                "http://localhost:3000/oauth2/redirect"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        User bannedUser = new User();
        bannedUser.setUsername("banned_alice");
        bannedUser.setEmail("alice@example.com");
        bannedUser.setRole(Role.USER);
        bannedUser.setIsBanned(true);
        bannedUser.setBanReason("Abuse");

        OAuth2User oauth2User = new DefaultOAuth2User(
                java.util.List.of(),
                Map.of("email", "alice@example.com", "name", "Alice"),
                "email");
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(oauth2User);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(bannedUser));

        handler.onAuthenticationSuccess(request, response, authentication);

        assertThat(response.getRedirectedUrl())
                .isEqualTo("http://localhost:3000/oauth2/redirect?error=Account%20is%20banned:%20Abuse");
        verify(authorizationRequestRepository).removeAuthorizationRequestCookies(request, response);
        verifyNoInteractions(jwtTokenProvider, refreshTokenService, exchangeCodeService);
    }
}
