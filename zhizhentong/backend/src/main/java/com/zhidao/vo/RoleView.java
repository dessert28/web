package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 角色视图，管理端角色列表与详情响应使用。
 *
 * <p>只暴露角色配置字段，不包含逻辑删除标记等内部列。
 */
public record RoleView(
        /** 角色主键 id */
        Long id,
        /** 角色编码，创建后不可修改 */
        String code,
        /** 角色展示名称 */
        String name,
        /** 角色说明，可为 null */
        String description,
        /** 权限串（逗号分隔），可为 null */
        String permissions,
        /** 是否启用 */
        Boolean enabled,
        /** 创建时间 */
        LocalDateTime createdAt,
        /** 最后更新时间 */
        LocalDateTime updatedAt
) {
}
