package com.comic.h.identity.config;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.comic.h.identity.enums.Role;

import lombok.RequiredArgsConstructor;

/**
 * Seeds demo accounts only in dev and local profiles.
 */
@Component
@Profile({"dev", "local"})
@RequiredArgsConstructor
public class DevDataInitializer implements CommandLineRunner {

    private final DataInitializer dataInitializer;

    @Override
    public void run(String... args) {
        dataInitializer.createAccountIfNotFound("user", Role.USER, "123456");
        dataInitializer.createAccountIfNotFound("translator", Role.TRANSLATOR, "123456");
    }
}
