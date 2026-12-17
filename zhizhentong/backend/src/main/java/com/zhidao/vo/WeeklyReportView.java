package com.zhidao.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 周报视图，管理端与公开周报列表共用。
 *
 * <p>公开接口只返回状态为 PUBLISHED 的记录，字段形状与管理端一致；
 * 不暴露逻辑删除标记。
 */
public record WeeklyReportView(
        /** 周报主键 id */
        Long id,
        /** 院区编码，可为 null 表示不限定院区 */
        String hospitalCode,
        /** 周报标题 */
        String title,
        /** 周开始日期（ISO yyyy-MM-dd） */
        LocalDate weekStart,
        /** 周结束日期（ISO yyyy-MM-dd） */
        LocalDate weekEnd,
        /** 周报正文 */
        String content,
        /** 提交人，可为 null */
        String submitter,
        /** 状态：DRAFT / SUBMITTED / PUBLISHED */
        String status,
        /** 创建时间 */
        LocalDateTime createdAt,
        /** 最后更新时间 */
        LocalDateTime updatedAt
) {
}
