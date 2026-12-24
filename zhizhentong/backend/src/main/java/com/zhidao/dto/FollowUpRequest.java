package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 医生创建随访计划。 */
public record FollowUpRequest(
        @NotBlank(message = "标题不能为空") @Size(max = 200) String title,
        @Size(max = 2000) String content,
        LocalDate dueDate
) {
}
