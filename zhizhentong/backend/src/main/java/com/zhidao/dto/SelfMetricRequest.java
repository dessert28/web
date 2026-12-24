package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** 患者自测指标录入。 */
public record SelfMetricRequest(
        @NotBlank(message = "指标类型不能为空") String metricType,
        @NotNull(message = "数值不能为空") Double value1,
        Double value2,
        String unit,
        @NotNull(message = "测量日期不能为空") LocalDate measuredAt,
        String note
) {
}
