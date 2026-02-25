package com.pacs.system.entity;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * 用户实体
 */
@Data
@Entity
@Table(name = "sys_user", indexes = {
    @Index(name = "idx_username", columnList = "username"),
    @Index(name = "idx_department", columnList = "department")
})
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 用户名 */
    @Column(name = "username", length = 64, nullable = false, unique = true)
    private String username;

    /** 密码 (加密存储) */
    @Column(name = "password", length = 256, nullable = false)
    private String password;

    /** 真实姓名 */
    @Column(name = "real_name", length = 128)
    private String realName;

    /** 邮箱 */
    @Column(name = "email", length = 256)
    private String email;

    /** 手机号 */
    @Column(name = "phone", length = 32)
    private String phone;

    /** 部门 */
    @Column(name = "department", length = 128)
    private String department;

    /** 角色：ADMIN-管理员，DOCTOR-医生，TECHNICIAN-技师，VIEWER-浏览用户 */
    @Column(name = "role", length = 32, nullable = false)
    @Enumerated(EnumType.STRING)
    private Role role = Role.VIEWER;

    /** 账户状态：0-正常，1-锁定，2-禁用 */
    @Column(name = "status", nullable = false)
    private Integer status = 0;

    /** 上次登录时间 */
    @Column(name = "last_login_time")
    private LocalDateTime lastLoginTime;

    /** 上次登录 IP */
    @Column(name = "last_login_ip", length = 64)
    private String lastLoginIp;

    /** 创建时间 */
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public enum Role {
        /** 管理员 */
        ADMIN,
        /** 医生 */
        DOCTOR,
        /** 技师 */
        TECHNICIAN,
        /** 浏览用户 */
        VIEWER
    }
}
