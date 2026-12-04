package com.zhidao.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 医生端免登录预问诊脱敏摘要视图。
 *
 * <p>缺失项统一使用空串或空数组，不使用 {@code null}，避免临床界面误判。
 */
public record DoctorBriefView(
        String chiefComplaint,
        String presentIllness,
        List<String> allergies,
        List<String> medications,
        List<String> chronicDiseases,
        List<String> completedExams,
        List<String> suggestions,
        LocalDateTime generatedAt
) {
}
