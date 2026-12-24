package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 家庭成员新增/修改。 */
public record FamilyMemberRequest(
        @NotBlank(message = "姓名不能为空") @Size(max = 64) String name,
        @Size(max = 20) String relation,
        Integer birthYear,
        String gender,
        String allergies,
        String chronics,
        String medications
) {
}
