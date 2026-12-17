package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 导诊规则配置（管理端可维护）。
 *
 * <p>三类规则共用一张表，通过 {@code ruleType} 区分：
 * <ul>
 *   <li>{@code RED_FLAG} 急症红线：命中即短路并输出 {@code content} 中的急救指引；</li>
 *   <li>{@code DEPARTMENT} 分诊科室：按 {@code pattern} 匹配症状，推荐
 *       {@code departments}（逗号分隔）并说明 {@code content} 理由；</li>
 *   <li>{@code SAFETY} 安全审查：命中回答中的越界内容后按 {@code action}
 *       执行改写/拦截/删除，{@code content} 为问题说明，{@code replacement}
 *       为改写文案。</li>
 * </ul>
 *
 * <p>{@code pattern} 是换行分隔的多条 Java 正则（每行一条）；管理端保存时会
 * 逐行编译校验，运行时由 GuidanceRuleService 编译成内存快照，修改后热更新。
 */
@Data
@TableName("guidance_rule")
public class GuidanceRule {

    public static final String TYPE_RED_FLAG = "RED_FLAG";
    public static final String TYPE_DEPARTMENT = "DEPARTMENT";
    public static final String TYPE_SAFETY = "SAFETY";

    public static final String ACTION_REWRITTEN = "rewritten";
    public static final String ACTION_BLOCKED = "blocked";
    public static final String ACTION_REMOVED = "removed";
    public static final String ACTION_FLAGGED = "flagged";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 规则类型：RED_FLAG / DEPARTMENT / SAFETY */
    private String ruleType;

    /** 规则编码，同类型内唯一（创建后不可修改） */
    private String code;

    /** 规则名称，供管理端展示 */
    private String name;

    /** 换行分隔的 Java 正则表达式 */
    private String pattern;

    /** 科室规则：推荐科室列表，逗号分隔 */
    private String departments;

    /** 安全规则：rewritten / blocked / removed / flagged */
    private String action;

    /** 安全规则：改写文案（action=rewritten 时必填） */
    private String replacement;

    /** 红线急救指引 / 科室理由 / 安全规则说明 */
    private String content;

    /** 是否启用；停用后运行时快照不加载该规则 */
    private Boolean enabled;

    /** 同类型内排序，数字小的先匹配 */
    private Integer sortOrder;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
