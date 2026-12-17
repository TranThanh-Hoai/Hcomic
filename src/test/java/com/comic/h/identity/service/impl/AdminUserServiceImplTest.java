package com.comic.h.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.comic.h.identity.dto.request.BanUserRequest;
import com.comic.h.identity.dto.response.AdminUserResponse;
import com.comic.h.identity.entity.User;
import com.comic.h.identity.mapper.UserMapper;
import com.comic.h.identity.repository.UserRepository;
import com.comic.h.identity.service.RefreshTokenService;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @Mock
    private RefreshTokenService refreshTokenService;

    @InjectMocks
    private AdminUserServiceImpl adminUserService;

    @Test
    void banUser_marksUserBannedAndRevokesRefreshTokens() {
        User user = User.builder()
                .userId(10L)
                .username("baduser")
                .isBanned(false)
                .build();

        BanUserRequest request = new BanUserRequest();
        request.setReason("Violation");

        AdminUserResponse expectedResponse = AdminUserResponse.builder()
                .userId(10L)
                .username("baduser")
                .isBanned(true)
                .banReason("Violation")
                .build();

        when(userRepository.findById(10L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userMapper.toAdminUserResponse(user)).thenReturn(expectedResponse);

        AdminUserResponse response = adminUserService.banUser(10L, request);

        assertThat(response.getIsBanned()).isTrue();
        assertThat(user.getIsBanned()).isTrue();
        assertThat(user.getBanReason()).isEqualTo("Violation");
        assertThat(user.getBannedAt()).isNotNull();
        verify(refreshTokenService).deleteByUser(user);
    }
}
