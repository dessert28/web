package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.common.BizException;
import com.zhidao.entity.SysAdminHospital;
import com.zhidao.mapper.SysAdminHospitalMapper;
import com.zhidao.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 读取当前登录管理员的院区数据范围。
 *
 * <p>范围来自 {@code sys_admin_hospital}，而不是请求参数。前端下拉只是
 * 展示口径，任何请求都可以被手工构造，所以真正的边界必须在这里按
 * 当前 JWT 对应的 user_id 查询。
 *
 * <p>“无绑定 = 平台管理员”是刻意保留的向后兼容：演示账号 {@code admin}
 * 与所有旧管理员不插绑定行，升级后行为不变；只有显式绑定了院区的账号
 * 才被收敛。
 */
@Service
@RequiredArgsConstructor
public class AdminScopeService {

    private final SysAdminHospitalMapper adminHospitalMapper;

    public AdminScope current() {
        long userId = CurrentUser.id();
        List<SysAdminHospital> rows = adminHospitalMapper.selectList(
                new LambdaQueryWrapper<SysAdminHospital>()
                        .eq(SysAdminHospital::getAdminUserId, userId));
        if (rows.isEmpty()) {
            return AdminScope.platformAdmin();
        }
        Set<String> codes = rows.stream()
                .map(SysAdminHospital::getHospitalCode)
                .filter(code -> code != null && !code.isBlank())
                .collect(Collectors.toUnmodifiableSet());
        return new AdminScope(false, codes);
    }

    /** 平台级操作（用户管理、公告、新建/删除院区）只允许平台管理员 */
    public void assertPlatform() {
        if (!current().platform()) {
            throw new BizException(40301, "该操作仅平台管理员可用");
        }
    }
}
