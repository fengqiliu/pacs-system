package com.pacs.system.config;

import com.pacs.system.entity.User;
import com.pacs.system.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 初始化数据加载器
 * 应用启动时创建默认用户
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataLoader implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        log.info("开始初始化默认用户数据...");

        // 创建管理员账号
        createDefaultUser(
                "admin",
                "admin",
                "系统管理员",
                "admin@pacs.com",
                "信息科",
                User.Role.ADMIN
        );

        // 创建医生账号
        createDefaultUser(
                "doctor",
                "doctor",
                "张医生",
                "doctor@pacs.com",
                "放射科",
                User.Role.DOCTOR
        );

        // 创建技师账号
        createDefaultUser(
                "technician",
                "technician",
                "李技师",
                "technician@pacs.com",
                "放射科",
                User.Role.TECHNICIAN
        );

        // 创建浏览用户账号
        createDefaultUser(
                "viewer",
                "viewer",
                "王医生",
                "viewer@pacs.com",
                "外科",
                User.Role.VIEWER
        );

        log.info("默认用户数据初始化完成");
    }

    /**
     * 创建默认用户（如果不存在）
     */
    private void createDefaultUser(String username, String password, String realName,
                                   String email, String department, User.Role role) {
        if (!userRepository.existsByUsername(username)) {
            User user = new User();
            user.setUsername(username);
            user.setPassword(passwordEncoder.encode(password));
            user.setRealName(realName);
            user.setEmail(email);
            user.setDepartment(department);
            user.setRole(role);
            user.setStatus(0); // 正常状态

            userRepository.save(user);
            log.info("创建默认用户：{} (角色：{}, 密码：{})", username, role, password);
        } else {
            log.debug("用户已存在：{}", username);
        }
    }
}
