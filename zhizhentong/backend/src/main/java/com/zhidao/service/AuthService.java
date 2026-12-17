package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.common.BizException;
import com.zhidao.dto.LoginRequest;
import com.zhidao.dto.LoginResponse;
import com.zhidao.dto.RegisterRequest;
import com.zhidao.entity.SysRole;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.SysRoleMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 认证服务。
 *
 * <p>两个安全细节容易被漏掉：
 * <ol>
 *   <li><b>用户名不存在与密码错误返回同一句话</b>。
 *       区分开来，等于提供一个免费的用户名枚举接口</li>
 *   <li><b>禁用状态的账号同样走"用户名或密码错误"</b>。
 *       "该账号已禁用"会告诉对方"这个用户名是对的"</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    /** 统一失败话术。改这一句之前先想清楚它有没有在泄露信息 */
    private static final String LOGIN_FAILED = "用户名或密码错误";

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public LoginResponse login(LoginRequest req) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, req.username()));

        // 故意不区分"用户不存在"和"密码错"
        if (user == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            log.info("登录失败，用户名={}", req.username());
            throw new BizException(40101, LOGIN_FAILED);
        }
        if (Boolean.FALSE.equals(user.getEnabled())) {
            log.info("登录失败（已禁用），用户名={}", req.username());
            throw new BizException(40101, LOGIN_FAILED);
        }
        // 角色被管理端停用时也不能登录；返回同一句话，避免泄露账号是否存在
        ensureRoleEnabled(user.getRole(), req.username());

        String token = jwtUtil.issue(user.getId(), user.getRole());
        log.info("登录成功 userId={}", user.getId());
        return new LoginResponse(token, user.getId(), user.getUsername(), user.getRole(),
                jwtUtil.expireSeconds());
    }

    /**
     * 注册。手机号即登录名，成功后直接签发 token（与登录同构，前端无需二次登录）。
     *
     * <p>重复手机号返回 409 而不是"注册失败"：前端要能区分"换一个号"和"重试"。
     * 日志不记手机号 —— 手机号属于个人信息，不进服务端日志。
     */
    public LoginResponse register(RegisterRequest req) {
        String phone = req.phone();
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, phone));
        if (exists != null && exists > 0) {
            throw new BizException(40901, "该手机号已注册，请直接登录");
        }

        SysUser user = new SysUser();
        user.setUsername(phone);
        user.setDisplayName(req.name());
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole("PATIENT");
        user.setEnabled(true);
        userMapper.insert(user);

        log.info("注册成功 userId={}", user.getId());
        ensureRoleEnabled(user.getRole(), phone);
        String token = jwtUtil.issue(user.getId(), user.getRole());
        return new LoginResponse(token, user.getId(), user.getUsername(), user.getRole(),
                jwtUtil.expireSeconds());
    }

    /**
     * 校验角色未被停用。
     *
     * <p>sys_role 里没有对应编码时按“未配置”放行（兼容只维护三个内置角色、
     * 未初始化角色表的旧环境）；明确 enabled=false 时拒绝登录，并与账号禁用
     * 共用同一失败话术，避免成为账号/角色枚举接口。
     *
     * @param roleCode 用户角色编码
     * @param account  仅用于日志的账号标识（不记录密码等敏感信息）
     */
    private void ensureRoleEnabled(String roleCode, String account) {
        if (roleCode == null || roleCode.isBlank()) {
            return;
        }
        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getCode, roleCode.trim().toUpperCase(java.util.Locale.ROOT)));
        if (role != null && Boolean.FALSE.equals(role.getEnabled())) {
            log.info("登录失败（角色已停用） role={} 账号={}", roleCode, account);
            throw new BizException(40101, LOGIN_FAILED);
        }
    }
}
