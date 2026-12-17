package com.comic.h.identity.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.Profile;

import com.comic.h.identity.enums.Role;

@ExtendWith(MockitoExtension.class)
class DevDataInitializerTest {

    @Mock
    private DataInitializer dataInitializer;

    @Test
    void hasDevAndLocalProfilesOnly() {
        Profile profile = DevDataInitializer.class.getAnnotation(Profile.class);
        assertNotNull(profile);
        assertArrayEquals(new String[] {"dev", "local"}, profile.value());
    }

    @Test
    void run_seedsDemoAccounts() {
        DevDataInitializer devDataInitializer = new DevDataInitializer(dataInitializer);

        devDataInitializer.run();

        verify(dataInitializer).createAccountIfNotFound("user", Role.USER, "123456");
        verify(dataInitializer).createAccountIfNotFound("translator", Role.TRANSLATOR, "123456");
    }
}
