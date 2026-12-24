package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 患者用药计划请求。times 为逗号分隔的 HH:mm（如 08:00,20:00）。 */
public record MedicationPlanRequest(
        @NotBlank(message = "药名不能为空") @Size(max = 128) String drugName,
        @Size(max = 64) String dose,
        @NotBlank(message = "服药时间不能为空") @Size(max = 200) String times,
        LocalDate startDate,
        LocalDate endDate,
        Boolean enabled
) {
}
