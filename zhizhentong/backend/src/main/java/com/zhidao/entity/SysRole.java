package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 系统角色与权限配置实体，对应 {@code sys_role} 表。
 *
 * <p>角色是数据而不是代码分支：启用/停用、名称与权限串都由管理端维护。
 * 三个内置角色（PATIENT / DOCTOR / ADMIN）是权限体系的地基，
 * 服务层禁止删除它们，避免把登录后唯一的角色配置删没。
 *
 * <p>管理端角色接口（{@code /api/admin/roles}）由 SecurityConfig 统一要求 ADMIN；
 * 角色编码创建后不可修改，逻辑删除由 MyBatis-Plus 的 {@code @TableLogic} 处理。
 */
@Data
@TableName("sys_role")
public class SysRole {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 角色编码，创建后不可修改；唯一约束由 uk_role_code 保证 */
    private String code;

    /** 角色展示名称，最长 64 位 */
    private String name;

    /** 角色说明，最长 500 位 */
    private String description;

    /** 权限串，逗号分隔；ADMIN 使用 * 表示全部，最长 1000 位 */
    private String permissions;

    /** 是否启用：true 启用 / false 停用 */
    private Boolean enabled;

    /** 创建时间，插入时由 MetaTimeHandler 自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 最后更新时间，插入/更新时由 MetaTimeHandler 自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记：0 正常 / 1 已删除；查询由逻辑删除插件自动追加过滤条件 */
    @TableLogic
    private Integer deleted;
}
