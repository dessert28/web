package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 管理端导诊规则视图。
 *
 * <p>返回全部可编辑字段，供规则配置页回显与修改；字段语义见 GuidanceRule。
 */
public record GuidanceRuleView(
        Long id,
        String ruleType,
        String code,
        String name,
        String pattern,
        String departments,
        String action,
        String replacement,
        String content,
        Boolean enabled,
        Integer sortOrder,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
