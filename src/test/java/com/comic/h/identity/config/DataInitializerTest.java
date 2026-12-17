package com.comic.h.identity.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.comic.h.identity.entity.User;
import com.comic.h.identity.enums.Role;
import com.comic.h.identity.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class DataInitializerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private DataInitializer dataInitializer;

    @BeforeEach
    void setUp() {
        dataInitializer = new DataInitializer(userRepository, passwordEncoder);
    }

    @Test
    void run_skipsAdminAndDemoAccounts_whenAdminEnvNotConfigured() throws Exception {
        ReflectionTestUtils.setField(dataInitializer, "adminUsername", "");
        ReflectionTestUtils.setField(dataInitializer, "adminPassword", "");

        dataInitializer.run();

        verify(userRepository, never()).save(any());
        verify(userRepository, never()).existsByUsername("user");
        verify(userRepository, never()).existsByUsername("translator");
    }

    @Test
    void run_throwsException_whenAdminPasswordIsWeak() {
        ReflectionTestUtils.setField(dataInitializer, "adminUsername", "admin");
        ReflectionTestUtils.setField(dataInitializer, "adminPassword", "123456");
        when(userRepository.existsByUsername("admin")).thenReturn(false);

        assertThrows(IllegalStateException.class, () -> dataInitializer.run());
        verify(userRepository, never()).save(any());
    }

    @Test
    void run_createsAdminAccount_whenAdminEnvConfiguredWithStrongPassword() throws Exception {
        ReflectionTestUtils.setField(dataInitializer, "adminUsername", "superadmin");
        ReflectionTestUtils.setField(dataInitializer, "adminPassword", "StrongAdmin#2026");
        when(userRepository.existsByUsername("superadmin")).thenReturn(false);
        when(passwordEncoder.encode("StrongAdmin#2026")).thenReturn("encoded-pw");

        dataInitializer.run();

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User saved = userCaptor.getValue();
        assertEquals("superadmin", saved.getUsername());
        assertEquals("encoded-pw", saved.getPassword());
        assertEquals(Role.ADMIN, saved.getRole());
    }

    @Test
    void run_skipsAdminCreation_whenAdminAlreadyExists() throws Exception {
        ReflectionTestUtils.setField(dataInitializer, "adminUsername", "superadmin");
        ReflectionTestUtils.setField(dataInitializer, "adminPassword", "StrongAdmin#2026");
        when(userRepository.existsByUsername("superadmin")).thenReturn(true);

        dataInitializer.run();

        verify(userRepository, never()).save(any());
    }
}
