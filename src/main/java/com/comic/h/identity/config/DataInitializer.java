package com.comic.h.identity.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.comic.h.common.util.UploadUtils;
import com.comic.h.identity.entity.User;
import com.comic.h.identity.enums.Role;
import com.comic.h.identity.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements CommandLineRunner {

    private static final int MIN_ADMIN_PASSWORD_LENGTH = 12;

    @Value("${app.upload.comic-dir:upload/comic}")
    private String comicUploadDir = "upload/comic";

    @Value("${app.upload.chapter-dir:upload/chapter}")
    private String chapterUploadDir = "upload/chapter";

    @Value("${ADMIN_USERNAME:}")
    private String adminUsername = "";

    @Value("${ADMIN_PASSWORD:}")
    private String adminPassword = "";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) throws Exception {
        initUploadDirectories();
        initAdminAccount();
    }

    private void initAdminAccount() {
        if (!StringUtils.hasText(adminUsername) || !StringUtils.hasText(adminPassword)) {
            log.info("Skipping initial admin account creation: ADMIN_USERNAME or ADMIN_PASSWORD not configured");
            return;
        }
        if (userRepository.existsByUsername(adminUsername)) {
            return;
        }
        if (!isStrongPassword(adminPassword)) {
            throw new IllegalStateException(
                    "ADMIN_PASSWORD must be at least 12 characters and include uppercase, lowercase, digit, and special character");
        }
        createAccountIfNotFound(adminUsername, Role.ADMIN, adminPassword);
    }

    private void initUploadDirectories() {
        try {
            UploadUtils.createDirectoryIfNotExists(comicUploadDir);
            UploadUtils.createDirectoryIfNotExists(chapterUploadDir);
            log.info("Initialized upload directories: {}, {}", comicUploadDir, chapterUploadDir);
        } catch (Exception e) {
            log.error("Failed to initialize upload directories: {}", e.getMessage(), e);
        }
    }

    void createAccountIfNotFound(String username, Role role, String rawPassword) {
        if (!userRepository.existsByUsername(username)) {
            User user = new User();
            user.setUsername(username);
            user.setPassword(passwordEncoder.encode(rawPassword));
            user.setRole(role);
            user.setDisplayName(username);
            userRepository.save(user);
            log.info("Registered initial account: username={}, role={}", username, role);
        }
    }

    static boolean isStrongPassword(String password) {
        if (password == null || password.length() < MIN_ADMIN_PASSWORD_LENGTH) {
            return false;
        }
        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        boolean hasSpecial = false;
        for (char c : password.toCharArray()) {
            if (Character.isUpperCase(c)) {
                hasUpper = true;
            } else if (Character.isLowerCase(c)) {
                hasLower = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            } else {
                hasSpecial = true;
            }
        }
        return hasUpper && hasLower && hasDigit && hasSpecial;
    }
}
