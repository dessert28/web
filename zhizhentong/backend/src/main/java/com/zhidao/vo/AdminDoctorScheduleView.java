package com.zhidao.vo;

import java.time.LocalDate;

/**
 * 管理端 · 医生排班列表项视图。
 *
 * <p>由 {@code GET /api/admin/doctors/{id}/schedules} 返回，
 * 包含停用排班，按 workDate、period 升序；受 ADMIN 权限保护。
 */
public record AdminDoctorScheduleView(
        /** 排班记录 id */
        Long id,

        /** 所属医生 id */
        Long doctorId,

        /** 排班日期 */
        LocalDate workDate,

        /** 时段：AM 或 PM */
        String period,

        /** 总号源数 */
        Integer totalSlots,

        /** 剩余号源数 */
        Integer remainingSlots,

        /** 启用状态：true 启用，false 停用 */
        Boolean enabled
) {
}
