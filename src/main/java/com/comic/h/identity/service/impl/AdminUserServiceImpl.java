package com.comic.h.identity.service.impl;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.comic.h.common.exception.ResourceNotFoundException;
import com.comic.h.identity.dto.request.BanUserRequest;
import com.comic.h.identity.dto.request.UpdateRoleRequest;
import com.comic.h.identity.dto.response.AdminUserResponse;
import com.comic.h.identity.entity.User;
import com.comic.h.identity.enums.Role;
import com.comic.h.identity.mapper.UserMapper;
import com.comic.h.identity.repository.UserRepository;
import com.comic.h.identity.service.AdminUserService;
import com.comic.h.identity.service.RefreshTokenService;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class AdminUserServiceImpl implements AdminUserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final RefreshTokenService refreshTokenService;

    @Transactional(readOnly = true)
    public Page<AdminUserResponse> searchUsers(String query, Role role, Boolean isBanned, Pageable pageable) {
        String cleanQuery = (query != null && !query.trim().isEmpty()) ? query.trim() : null;
        Page<User> users = userRepository.searchUsers(cleanQuery, role, isBanned, pageable);
        return users.map(userMapper::toAdminUserResponse);
    }

    public AdminUserResponse banUser(Long userId, BanUserRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        user.setIsBanned(true);
        user.setBanReason(request.getReason());
        user.setBannedAt(LocalDateTime.now());

        User savedUser = userRepository.save(user);
        refreshTokenService.deleteByUser(savedUser);
        return userMapper.toAdminUserResponse(savedUser);
    }

    public AdminUserResponse unbanUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        user.setIsBanned(false);
        user.setBanReason(null);
        user.setBannedAt(null);

        User savedUser = userRepository.save(user);
        refreshTokenService.deleteByUser(savedUser);
        return userMapper.toAdminUserResponse(savedUser);
    }

    public AdminUserResponse updateUserRole(Long userId, UpdateRoleRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        user.setRole(request.getRole());
        User savedUser = userRepository.save(user);
        refreshTokenService.deleteByUser(savedUser);
        return userMapper.toAdminUserResponse(savedUser);
    }
}