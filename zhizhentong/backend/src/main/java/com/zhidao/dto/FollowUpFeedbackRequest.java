package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 患者随访反馈表单。 */
public record FollowUpFeedbackRequest(
        @NotBlank(message = "症状变化不能为空") String symptomChange,
        @Size(max = 1000) String symptomNote,
        String medicationAdherence,
        @Size(max = 500) String medicationNote,
        Boolean rechecked,
        LocalDate recheckedDate,
        @Size(max = 1000) String note
) {
}
