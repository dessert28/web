package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.RoleRequest;
import com.zhidao.entity.SysRole;
import com.zhidao.mapper.SysRoleMapper;
import com.zhidao.vo.RoleView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 管理端 · 角色与权限服务。
 *
 * <p>权限边界：上层 Controller 位于 {@code /api/admin/roles}，由 SecurityConfig
 * 统一要求 ADMIN；本层负责业务规则与异常码映射（40000 参数/内置保护、
 * 40400 不存在、40900 编码冲突）。
 *
 * <p>两条不可越过的规则：
 * <ol>
 *   <li><b>角色编码创建后不可修改</b>。权限引用与前端展示都按编码识别角色，
 *       PUT 时保留原编码，请求体里的 code 仅作为格式校验与兼容字段。</li>
 *   <li><b>内置角色不允许删除</b>。PATIENT / DOCTOR / ADMIN 是登录与权限
 *       体系的地基，删掉会让整个系统没有可用的角色配置。</li>
 * </ol>
 *
 * <p>写操作均标注 {@code @Transactional}，校验失败抛出的 {@link BizException}
 * 会触发事务回滚；查询方法只读、不加事务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleService {

    private static final Set<String> BUILTIN_CODES = Set.of("PATIENT", "DOCTOR", "ADMIN");

    private static final Pattern CODE_PATTERN = Pattern.compile("[A-Z_]{2,20}");

    private static final long MAX_PAGE_SIZE = 100;

    private final SysRoleMapper roleMapper;

    /**
     * 分页查询角色列表。
     *
     * <p>keyword 非空时同时匹配 code 或 name（使用括号包裹 OR 条件，避免绕过其他过滤）；
     * 结果按 id 升序，保证内置角色稳定排在前面。page/size 会被收敛到合法范围
     * （page 最小 1，size 限制在 1-100），避免一次拉取整表。
     *
     * @param keyword 角色编码或名称关键词，可为 null/空白
     * @param page    页码，从 1 开始
     * @param size    每页条数，最大 100
     * @return 分页后的角色视图
     */
    public PageResult<RoleView> page(String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<SysRole> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // 括号必须由 and(...) 生成，否则 OR 会绕过其他过滤条件
            qw.and(w -> w.like(SysRole::getCode, kw)
                    .or().like(SysRole::getName, kw));
        }
        qw.orderByAsc(SysRole::getId);

        Page<SysRole> result = roleMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<RoleView> records = result.getRecords().stream().map(this::toView).toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 创建自定义角色。
     *
     * <p>编码会 trim 并转大写，按 {@code [A-Z_]{2,20}} 校验（HTTP 层另由 RoleRequest 的
     * {@code @Pattern} 提前拦截小写）；名称必填且最长 64 位。
     * 编码已存在时抛 {@link BizException}(40900)，并发插入命中唯一索引时也捕获
     * {@link DuplicateKeyException} 并映射为同样的 40900。description/permissions
     * 空白串归一为 null，enabled 缺省为 true。
     *
     * <p>事务：方法标注 {@code @Transactional}，写入失败整体回滚。
     *
     * @param req 角色创建请求
     * @return 新角色主键 id
     */
    @Transactional
    public Long create(RoleRequest req) {
        String code = normalizeCode(req.code());
        Long exists = roleMapper.selectCount(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getCode, code));
        if (exists != null && exists > 0) {
            throw new BizException(40900, "角色编码已存在，请换一个");
        }

        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(requireName(req.name()));
        role.setDescription(trimToNull(req.description()));
        role.setPermissions(trimToNull(req.permissions()));
        role.setEnabled(req.enabled() == null ? Boolean.TRUE : req.enabled());
        try {
            roleMapper.insert(role);
        } catch (DuplicateKeyException e) {
            // 并发创建或唯一索引命中（含历史逻辑删除记录占用的编码）
            throw new BizException(40900, "角色编码已存在，请换一个");
        }
        return role.getId();
    }

    /**
     * 更新角色。
     *
     * <p>只允许修改 name/description/permissions/enabled：请求体里的 code 被忽略，
     * 数据库原编码保持不变。角色不存在抛 40400；名称/编码格式不合法抛 40000。
     * enabled 为 null 时保留原启用状态，空白描述/权限串归一为 null。
     *
     * <p>事务：方法标注 {@code @Transactional}，失败回滚。
     *
     * @param id  角色主键
     * @param req 角色更新请求
     */
    @Transactional
    public void update(long id, RoleRequest req) {
        SysRole role = requireRole(id);

        // code 不可改：保留数据库中的原编码
        role.setName(requireName(req.name()));
        role.setDescription(trimToNull(req.description()));
        role.setPermissions(trimToNull(req.permissions()));
        if (req.enabled() != null) {
            role.setEnabled(req.enabled());
        }
        roleMapper.updateById(role);
    }

    /**
     * 逻辑删除自定义角色。
     *
     * <p>先查询角色，不存在抛 40400；若编码属于内置角色 PATIENT / DOCTOR / ADMIN，
     * 抛 40000 拒绝删除。删除通过 MyBatis-Plus 逻辑删除插件完成（deleted 置 1），
     * 不是物理删除。
     *
     * <p>事务：方法标注 {@code @Transactional}，失败回滚。
     *
     * @param id 角色主键
     */
    @Transactional
    public void delete(long id) {
        SysRole role = requireRole(id);
        if (role.getCode() != null && BUILTIN_CODES.contains(role.getCode().toUpperCase(Locale.ROOT))) {
            throw new BizException(40000, "内置角色不允许删除");
        }
        roleMapper.deleteById(id);
    }

    /* ============================ 内部 ============================ */

    private SysRole requireRole(long id) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) {
            throw new BizException(40400, "角色不存在");
        }
        return role;
    }

    private String normalizeCode(String raw) {
        String code = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw new BizException(40000, "角色编码只能包含 2-20 位大写字母或下划线");
        }
        return code;
    }

    private String requireName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new BizException(40000, "角色名称不能为空");
        }
        if (name.length() > 64) {
            throw new BizException(40000, "角色名称最长 64 位");
        }
        return name;
    }

    private String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private RoleView toView(SysRole r) {
        return new RoleView(r.getId(), r.getCode(), r.getName(), r.getDescription(),
                r.getPermissions(), r.getEnabled(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
