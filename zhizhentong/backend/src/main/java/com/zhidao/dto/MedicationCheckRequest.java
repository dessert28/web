package com.zhidao.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

/** 用药/过敏文字核对请求。allergies/currentMedications 缺省取当前成员档案。 */
public record MedicationCheckRequest(
        @Size(max = 128, message = "药名过长") String candidate,
        List<String> allergies,
        List<String> currentMedications
) {
}
