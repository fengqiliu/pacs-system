package com.pacs.system.controller;

import com.pacs.system.dto.ApiResponse;
import com.pacs.system.dto.LoginRequest;
import com.pacs.system.dto.LoginResponse;
import com.pacs.system.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 认证控制器
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /**
     * 用户登录
     */
    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ApiResponse.ok(response, "登录成功");
    }

    /**
     * 用户登出
     */
    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        authService.logout();
        return ApiResponse.ok(null, "登出成功");
    }

    /**
     * 获取当前用户信息
     */
    @GetMapping("/me")
    public ApiResponse<LoginResponse.UserInfo> getCurrentUser() {
        LoginResponse.UserInfo userInfo = authService.getCurrentUser();
        if (userInfo == null) {
            return ApiResponse.fail("SYS_000_0003", "未授权访问");
        }
        return ApiResponse.ok(userInfo);
    }

    /**
     * 刷新 Token
     */
    @PostMapping("/refresh")
    public ApiResponse<LoginResponse> refreshToken(@RequestHeader("Authorization") String authorization) {
        String token = authorization.replace("Bearer ", "");
        String newToken = authService.refreshToken(token);
        
        LoginResponse.UserInfo userInfo = authService.getCurrentUser();
        
        LoginResponse response = LoginResponse.builder()
                .accessToken(newToken)
                .tokenType("Bearer")
                .expiresIn(86400L)
                .user(userInfo)
                .build();
        
        return ApiResponse.ok(response, "Token 刷新成功");
    }
}
