package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 院内公共资源（就医指南、健康教育资料等）。
 *
 * <p><b>职责</b>：持久化院方发布的公共资料，对应 {@code shared_resource} 表。
 *
 * <p><b>业务边界</b>：{@code enabled} 控制患者端是否可见（患者端查询强制
 * 只取启用项）；管理端分页能看到启用与停用两种状态。资源维护属于管理端
 * 能力，接口权限由 {@code /api/admin/**} 的 ADMIN 规则统一保护。
 */
@Data
@TableName("shared_resource")
public class SharedResource {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属院区编码；为空表示全院共享资源 */
    private String hospitalCode;

    /** 资源标题，必填，最长 200 位 */
    private String title;

    /** 资源类型，如 GUIDE（就医指南）/ EDUCATION（健康教育），入库统一大写 */
    private String resourceType;

    /** 资源简介，选填，最长 1000 位 */
    private String description;

    /** 跳转链接，选填；可以是站内路径或外部 URL */
    private String url;

    /** 是否启用：true 患者端可见，false 仅管理端可见 */
    private Boolean enabled;

    /** 创建时间，由 MyBatis-Plus 自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 更新时间，由 MyBatis-Plus 自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记：0 未删除 / 1 已删除 */
    @TableLogic
    private Integer deleted;
}
