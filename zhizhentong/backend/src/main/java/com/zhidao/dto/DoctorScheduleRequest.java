package com.zhidao.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

/**
 * 管理端新增 / 修改医生排班请求。
 *
 * <p>仅由 {@code AdminDoctorController} 的排班端点接收，受 ADMIN 权限保护。
 * 校验约束含义：医生必须存在（不存在 40400）、时段只能是 AM/PM、
 * 号源数量非负且 remainingSlots 不得大于 totalSlots（否则 40000）。
 * 新增排班时路径中的医生 id 优先于请求体 doctorId。
 */
public record DoctorScheduleRequest(
        /** 所属医生 id，必填；Service 会校验医生存在 */
        @NotNull(message = "医生不能为空")
        Long doctorId,

        /** 排班日期，必填；具体就诊时间由 period 推导 */
        @NotNull(message = "排班日期不能为空")
        LocalDate workDate,

        /** 时段，必填，只允许 AM（08:30）或 PM（14:00） */
        @NotBlank(message = "时段不能为空")
        @Pattern(regexp = "AM|PM", message = "时段只能是 AM 或 PM")
        String period,

        /** 总号源数，必填且不能小于 0 */
        @NotNull(message = "总号源不能为空")
        @Min(value = 0, message = "总号源不能小于 0")
        Integer totalSlots,

        /** 剩余可预约号源数，必填、不能小于 0，且 Service 会校验不能大于 totalSlots */
        @NotNull(message = "剩余号源不能为空")
        @Min(value = 0, message = "剩余号源不能小于 0")
        Integer remainingSlots,

        /** 是否启用，选填；为空时新建默认启用，更新时保留原状态 */
        Boolean enabled
) {
}
