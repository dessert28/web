package com.zjsru.service;

import com.zjsru.mapper.UserMapper;
import com.zjsru.domain.Users;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

// DatabaseUserDetailsService.java
@Service
@RequiredArgsConstructor
public class DataBaseUserDetailsService implements UserDetailsService {

    // 通过mapper接口查询用户基本信息
    private final UserMapper userMapper;

    /**
     * 根据用户名加载用户信息
     *
     * @param username 用户名
     * @return UserDetails 用户详情
     * @throws UsernameNotFoundException 用户不存在异常
     */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {

        //1、调用mapper接口中的findByUsername方法去数据库中查询用户基本信息
        Users user = userMapper.findByUsername(username);
        //2、验证查询是否成功，如果用户不存在，抛出UsernameNotFoundException异常
        if (user == null) {
            throw new UsernameNotFoundException("用户不存在: " + username);
        }
        //3、查询用户角色，为后续分配权限做准备
        List<Users> roles = userMapper.findRolesByUserId(user.getId());
        //4、将角色列表转换为Spring Security能够识别的格式
        List<GrantedAuthority> authorities = new ArrayList<>();
        for (Users role : roles) { // Changed from SysRole to Users
            // 为每个角色名称添加"ROLE_"前缀，这是Spring Security的约定
            SimpleGrantedAuthority authority = new SimpleGrantedAuthority("ROLE_" + role.getUsername());
            authorities.add(authority);
        }
        //5、构建UserDetails对象，用于后续的认证处理
        UserDetails userDetails = User.builder()
                .username(user.getUsername())
                .password(user.getPassword())
                .authorities(authorities)
                .disabled(!Boolean.TRUE.equals(user.getStatus()))
                .build();
        return userDetails;
    }
}
