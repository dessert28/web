package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 医生端变更患者预约状态请求。
 *
 * <p>只允许提交三个真正由医生/院方推动的目标状态：
 * 待确认 → 已确认（CONFIRMED）、已确认 → 已完成（COMPLETED）、
 * 未开始 → 已取消（CANCELLED）。具体某个源状态能否迁移到目标状态
 * 由 {@code BookingService} 的状态机校验，非法迁移返回 40901。
 *
 * @param status 目标状态，只能是 CONFIRMED / COMPLETED / CANCELLED
 */
public record DoctorBookingStatusRequest(
        @NotBlank(message = "目标状态不能为空")
        @Pattern(regexp = "CONFIRMED|COMPLETED|CANCELLED",
                message = "目标状态只能是 CONFIRMED / COMPLETED / CANCELLED")
        String status
) {
}
