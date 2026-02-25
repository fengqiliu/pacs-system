package com.pacs.system.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 用户登录响应
 */
@Data
@Builder
public class LoginResponse {

    /** 访问令牌 */
    private String accessToken;

    /** 令牌类型 */
    private String tokenType;

    /** 过期时间 (秒) */
    private Long expiresIn;

    /** 用户信息 */
    private UserInfo user;

    @Data
    @Builder
    public static class UserInfo {
        private Long id;
        private String username;
        private String realName;
        private String email;
        private String role;
    }
}
