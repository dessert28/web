package com.zjsru.sy3.service;

import com.zjsru.sy3.domain.SysUser;
import com.zjsru.sy3.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Spring Security 数据库用户认证服务：从 sys_user / sys_role / sys_user_role 加载用户与角色。
 */
@Service
@RequiredArgsConstructor
public class DataBaseUserDetailsService implements UserDetailsService {

    private final UserMapper userMapper;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SysUser user = userMapper.findByUsername(username);
        if (user == null) {
            throw new UsernameNotFoundException("用户不存在: " + username);
        }
        List<String> roleNames = userMapper.findRoleNamesByUserId(user.getId());
        List<GrantedAuthority> authorities = roleNames.stream()
                .filter(name -> name != null && !name.isBlank())
                .<GrantedAuthority>map(name -> new SimpleGrantedAuthority("ROLE_" + name.trim()))
                .toList();

        return User.builder()
                .username(user.getUsername())
                .password(user.getPassword())
                .authorities(authorities)
                .disabled(!Boolean.TRUE.equals(user.getEnabled()))
                .build();
    }
}
