package com.pacs.system.controller;

import com.pacs.system.dto.ApiResponse;
import com.pacs.system.dto.LoginRequest;
import com.pacs.system.dto.LoginResponse;
import com.pacs.system.entity.User;
import org.springframework.web.bind.annotation.*;

/**
 * 认证控制器
 * TODO: 实现完整的 JWT 认证逻辑
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    /**
     * 用户登录
     */
    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@RequestBody LoginRequest request) {
        // TODO: 实现真实的登录逻辑
        // 这里仅返回模拟数据
        
        LoginResponse.UserInfo userInfo = LoginResponse.UserInfo.builder()
                .id(1L)
                .username(request.getUsername())
                .realName("测试医生")
                .email("test@example.com")
                .role("DOCTOR")
                .build();

        LoginResponse response = LoginResponse.builder()
                .accessToken("mock_jwt_token_" + System.currentTimeMillis())
                .tokenType("Bearer")
                .expiresIn(86400L)
                .user(userInfo)
                .build();

        return ApiResponse.ok(response, "登录成功");
    }

    /**
     * 用户登出
     */
    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        return ApiResponse.ok(null, "登出成功");
    }

    /**
     * 获取当前用户信息
     */
    @GetMapping("/me")
    public ApiResponse<LoginResponse.UserInfo> getCurrentUser() {
        // TODO: 从 Token 中解析用户信息
        LoginResponse.UserInfo userInfo = LoginResponse.UserInfo.builder()
                .id(1L)
                .username("admin")
                .realName("管理员")
                .email("admin@example.com")
                .role("ADMIN")
                .build();
        return ApiResponse.ok(userInfo);
    }
}
