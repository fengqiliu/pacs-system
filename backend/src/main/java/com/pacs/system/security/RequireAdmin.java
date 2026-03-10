package com.pacs.system.security;

import java.lang.annotation.*;

/**
 * 需要管理员权限
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireAdmin {
}
