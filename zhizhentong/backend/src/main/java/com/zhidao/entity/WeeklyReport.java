package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 医院周报实体，对应 {@code weekly_report} 表。
 *
 * <p>状态只允许 DRAFT / SUBMITTED / PUBLISHED：
 * 管理端（{@code /api/admin/weekly-reports}，ADMIN）能看到全部状态；
 * 公开接口（{@code GET /api/weekly-reports}，permitAll）只返回 PUBLISHED，
 * 且按周起始日期倒序。
 */
@Data
@TableName("weekly_report")
public class WeeklyReport {

    /** 草稿：仅管理端可见，可通过更新接口继续编辑 */
    public static final String STATUS_DRAFT = "DRAFT";

    /** 已提交：仅管理端可见，尚未发布到公开列表 */
    public static final String STATUS_SUBMITTED = "SUBMITTED";

    /** 已发布：唯一会出现在公开周报列表中的状态 */
    public static final String STATUS_PUBLISHED = "PUBLISHED";

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 院区编码，可为空表示不限定院区 */
    private String hospitalCode;

    /** 周报标题，必填，最长 200 位 */
    private String title;

    /** 周开始日期（含），不能晚于 weekEnd */
    private LocalDate weekStart;

    /** 周结束日期（含），不能早于 weekStart */
    private LocalDate weekEnd;

    /** 周报正文，TEXT 类型，公开后整段展示 */
    private String content;

    /** 提交人展示名，可为空，最长 64 位 */
    private String submitter;

    /** 周报状态：DRAFT / SUBMITTED / PUBLISHED */
    private String status;

    /** 创建时间，插入时由 MetaTimeHandler 自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 最后更新时间，插入/更新时由 MetaTimeHandler 自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记：0 正常 / 1 已删除；查询与统计均自动排除已删除记录 */
    @TableLogic
    private Integer deleted;
}
