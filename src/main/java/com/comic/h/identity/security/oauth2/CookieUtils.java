package com.comic.h.identity.security.oauth2;

import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public final class CookieUtils {

    private CookieUtils() {
    }

    public static Optional<Cookie> getCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null && cookies.length > 0) {
            for (Cookie cookie : cookies) {
                if (cookie.getName().equals(name)) {
                    return Optional.of(cookie);
                }
            }
        }
        return Optional.empty();
    }

    public static void addCookie(HttpServletRequest request, HttpServletResponse response,
                                 String name, String value, int maxAge) {
        addCookie(response, name, value, maxAge, isSecureRequest(request));
    }

    public static void addCookie(HttpServletResponse response, String name, String value,
                                 int maxAge, boolean secure) {
        writeCookie(response, name, value, maxAge, secure);
    }

    public static void deleteCookie(HttpServletRequest request, HttpServletResponse response, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null && cookies.length > 0) {
            boolean secure = isSecureRequest(request);
            for (Cookie cookie : cookies) {
                if (cookie.getName().equals(name)) {
                    writeCookie(response, name, "", 0, secure);
                }
            }
        }
    }

    private static void writeCookie(HttpServletResponse response, String name, String value,
                                    int maxAge, boolean secure) {
        ResponseCookie cookie = ResponseCookie.from(name, value)
                .path("/")
                .httpOnly(true)
                .secure(secure)
                .maxAge(maxAge)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private static boolean isSecureRequest(HttpServletRequest request) {
        return request != null && request.isSecure();
    }
}
