package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 院内公共资源视图，患者端与管理端共用。
 *
 * <p>两端数据结构一致，差别只在查询口径：患者端只返回
 * {@code enabled=true} 的资源，管理端分页返回全部状态。
 */
public record SharedResourceView(
        /** 资源 id */
        Long id,
        /** 所属院区编码；空表示全院共享 */
        String hospitalCode,
        /** 资源标题 */
        String title,
        /** 资源类型，如 GUIDE / EDUCATION */
        String resourceType,
        /** 资源简介，可为空 */
        String description,
        /** 跳转链接，可为空 */
        String url,
        /** 是否启用（患者端是否可见） */
        Boolean enabled,
        /** 创建时间 */
        LocalDateTime createdAt,
        /** 更新时间 */
        LocalDateTime updatedAt
) {
}
