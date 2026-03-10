package com.pacs.system.service;

import com.pacs.system.dto.LoginRequest;
import com.pacs.system.dto.LoginResponse;
import com.pacs.system.entity.User;
import com.pacs.system.repository.UserRepository;
import com.pacs.system.security.JwtTokenProvider;
import com.pacs.system.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 认证服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    /**
     * 用户登录
     */
    @Transactional
    public LoginResponse login(LoginRequest request) {
        try {
            // 认证
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            request.getUsername(),
                            request.getPassword()
                    )
            );

            SecurityContextHolder.getContext().setAuthentication(authentication);

            // 生成 Token
            String token = jwtTokenProvider.generateToken(authentication);

            // 获取用户信息
            UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
            
            // 更新登录信息
            User user = userPrincipal.getId() != null ? 
                    userRepository.findById(userPrincipal.getId()).orElseThrow() :
                    userRepository.findByUsername(request.getUsername()).orElseThrow();
            
            user.setLastLoginTime(LocalDateTime.now());
            user.setLastLoginIp(getClientIp());
            userRepository.save(user);

            log.info("用户登录成功：{}", request.getUsername());

            return LoginResponse.builder()
                    .accessToken(token)
                    .tokenType("Bearer")
                    .expiresIn(jwtTokenProvider.getExpirationFromToken(token).getTime() - System.currentTimeMillis())
                    .user(LoginResponse.UserInfo.builder()
                            .id(user.getId())
                            .username(user.getUsername())
                            .realName(user.getRealName())
                            .email(user.getEmail())
                            .role(user.getRole().name())
                            .build())
                    .build();

        } catch (DisabledException e) {
            log.warn("用户已被禁用：{}", request.getUsername());
            throw new RuntimeException("用户已被禁用");
        } catch (BadCredentialsException e) {
            log.warn("用户名或密码错误：{}", request.getUsername());
            throw new RuntimeException("用户名或密码错误");
        } catch (Exception e) {
            log.error("登录失败", e);
            throw new RuntimeException("登录失败：" + e.getMessage());
        }
    }

    /**
     * 用户登出
     */
    @Transactional
    public void logout() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            String username = authentication.getName();
            log.info("用户登出：{}", username);
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * 获取当前登录用户
     */
    @Transactional(readOnly = true)
    public LoginResponse.UserInfo getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        
        if (authentication == null || !authentication.isAuthenticated() || 
            "anonymousUser".equals(authentication.getPrincipal())) {
            return null;
        }

        UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();
        
        return LoginResponse.UserInfo.builder()
                .id(userPrincipal.getId())
                .username(userPrincipal.getUsername())
                .realName(userPrincipal.getRealName())
                .email(userPrincipal.getEmail())
                .role(userPrincipal.getRole().name())
                .build();
    }

    /**
     * 刷新 Token
     */
    @Transactional
    public String refreshToken(String token) {
        if (jwtTokenProvider.validateToken(token)) {
            return jwtTokenProvider.refreshToken(token);
        }
        throw new RuntimeException("Token 无效或已过期");
    }

    /**
     * 创建用户
     */
    @Transactional
    public User createUser(User user) {
        // 检查用户名是否存在
        if (userRepository.existsByUsername(user.getUsername())) {
            throw new RuntimeException("用户名已存在");
        }
        
        // 加密密码
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        user.setStatus(0); // 默认正常状态
        
        User savedUser = userRepository.save(user);
        log.info("创建用户成功：{}", user.getUsername());
        
        return savedUser;
    }

    /**
     * 修改密码
     */
    @Transactional
    public void changePassword(String oldPassword, String newPassword) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String username = authentication.getName();
        
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("用户不存在"));
        
        // 验证旧密码
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw new RuntimeException("原密码错误");
        }
        
        // 更新密码
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        
        log.info("用户修改密码成功：{}", username);
    }

    /**
     * 获取客户端 IP
     */
    private String getClientIp() {
        // 简化实现，实际应从 RequestContextHolder 获取
        return "127.0.0.1";
    }
}
