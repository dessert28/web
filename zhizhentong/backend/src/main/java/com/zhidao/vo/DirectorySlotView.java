package com.zhidao.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 公开目录 · 医生排班号源视图。
 *
 * <p>用于医生详情里的未来排班，以及
 * {@code GET /api/directory/doctors/{id}/slots} 的可预约号源列表。
 * 公开号源端点只返回启用、余量大于 0 且日期不早于今天的记录。
 */
public record DirectorySlotView(
        /** 排班记录 id（doctor_schedule.id） */
        Long scheduleId,

        /** 所属医生 id */
        Long doctorId,

        /** 排班日期（yyyy-MM-dd） */
        LocalDate workDate,

        /** 时段：AM（上午）或 PM（下午） */
        String period,

        /** 推导出的就诊时间：AM=08:30，PM=14:00（LocalDateTime） */
        LocalDateTime visitTime,

        /** 总号源数 */
        Integer totalSlots,

        /** 剩余可预约号源数 */
        Integer remainingSlots
) {
}
