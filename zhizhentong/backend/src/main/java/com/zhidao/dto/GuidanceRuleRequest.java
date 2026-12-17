package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 管理端新增 / 修改导诊规则请求。
 *
 * <p>字段含义随 ruleType 变化：
 * RED_FLAG 需要 content（急救指引）；DEPARTMENT 需要 departments（科室列表）
 * 与 content（推荐理由）；SAFETY 需要 action（rewritten/blocked/removed/flagged），
 * 其中 rewritten 还需要 replacement（改写文案）。更细的规则由 Service 校验。
 */
public record GuidanceRuleRequest(
        @NotBlank(message = "规则类型不能为空")
        @Pattern(regexp = "RED_FLAG|DEPARTMENT|SAFETY",
                message = "规则类型只能是 RED_FLAG / DEPARTMENT / SAFETY")
        String ruleType,

        @NotBlank(message = "规则编码不能为空")
        @Pattern(regexp = "[A-Za-z0-9_]{2,40}",
                message = "规则编码只能是 2-40 位字母、数字或下划线")
        String code,

        @NotBlank(message = "规则名称不能为空")
        @Size(max = 128, message = "规则名称最长 128 位")
        String name,

        @NotBlank(message = "匹配正则不能为空")
        String pattern,

        @Size(max = 500, message = "科室列表最长 500 位")
        String departments,

        @Size(max = 20, message = "动作最长 20 位")
        String action,

        @Size(max = 1000, message = "改写文案最长 1000 位")
        String replacement,

        @Size(max = 2000, message = "说明内容最长 2000 位")
        String content,

        Boolean enabled,

        Integer sortOrder
) {
}
