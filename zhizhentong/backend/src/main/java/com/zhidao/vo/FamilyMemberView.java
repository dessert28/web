package com.zhidao.vo;

import java.util.List;

/** 统一展示本人（id=0）与家庭成员。 */
public record FamilyMemberView(
        Long id,
        String name,
        String relation,
        Integer birthYear,
        String gender,
        List<String> allergies,
        List<String> chronics,
        List<String> medications,
        boolean self
) {
}
