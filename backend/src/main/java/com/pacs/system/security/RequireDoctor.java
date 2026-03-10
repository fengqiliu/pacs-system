package com.pacs.system.security;

import java.lang.annotation.*;

/**
 * 需要医生权限
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireDoctor {
}
