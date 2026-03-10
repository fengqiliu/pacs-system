package com.pacs.system.security;

import com.pacs.system.entity.User;
import com.pacs.system.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户详情服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "用户不存在：" + username));

        // 检查用户状态
        if (user.getStatus() == 2) {
            throw new UsernameNotFoundException("用户已被禁用：" + username);
        }

        return UserPrincipal.create(user);
    }

    /**
     * 根据 ID 加载用户
     */
    @Transactional(readOnly = true)
    public UserDetails loadUserById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "用户不存在：ID=" + id));

        if (user.getStatus() == 2) {
            throw new UsernameNotFoundException("用户已被禁用：ID=" + id);
        }

        return UserPrincipal.create(user);
    }
}
