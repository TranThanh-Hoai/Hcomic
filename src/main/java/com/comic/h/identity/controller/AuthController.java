package com.comic.h.identity.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.comic.h.identity.dto.request.LoginRequest;
import com.comic.h.identity.dto.request.LogoutRequest;
import com.comic.h.identity.dto.request.OAuth2ExchangeRequest;
import com.comic.h.identity.dto.request.RefreshTokenRequest;
import com.comic.h.identity.dto.request.RegisterRequest;
import com.comic.h.identity.dto.response.AuthResponse;
import com.comic.h.identity.dto.response.RegisterResponse;
import com.comic.h.identity.security.oauth2.OAuth2ExchangeCodeService;
import com.comic.h.identity.service.AuthService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService userService;
    private final OAuth2ExchangeCodeService oauth2ExchangeCodeService;

    @PostMapping("/register")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest userRequest) {
        return ResponseEntity.ok(userService.register(userRequest));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest userRequest) {
        return ResponseEntity.ok(userService.login(userRequest));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(userService.refreshToken(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(@Valid @RequestBody LogoutRequest request) {
        userService.logout(request);
        return ResponseEntity.ok(Map.of("message", "Logout successful!"));
    }

    @PostMapping("/oauth2/exchange")
    public ResponseEntity<AuthResponse> exchangeOAuth2Code(@Valid @RequestBody OAuth2ExchangeRequest request) {
        return ResponseEntity.ok(oauth2ExchangeCodeService.exchangeCode(request.getCode()));
    }

    @GetMapping("/hello")
    public String hello() {
        return "hello";
    }
}
