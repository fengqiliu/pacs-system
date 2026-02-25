package com.pacs.system.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 用户登录请求
 */
@Data
@Builder
public class LoginRequest {

    /** 用户名 */
    private String username;

    /** 密码 */
    private String password;

    /** 记住我 */
    private boolean rememberMe;
}
