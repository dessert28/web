package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.service.DoctorAiDiagnosisService;
import com.zhidao.vo.DoctorAiDiagnosisView;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 医生端智能辅助诊断。
 *
 * <p>权限边界：{@code /api/doctor/patients/**} 由 SecurityConfig 要求
 * {@code hasAnyRole("DOCTOR","ADMIN")}，未登录 401、患者 403。
 * 返回结果仅作辅助参考，不构成诊断或处方；固定免责声明随结果返回。
 */
@RestController
@RequestMapping("/api/doctor/patients")
@RequiredArgsConstructor
public class DoctorAiDiagnosisController {

    private final DoctorAiDiagnosisService diagnosisService;

    /**
     * 为指定患者生成 AI 辅助诊断建议。
     *
     * <p>无请求体。userId 由 Service 校验必须是 PATIENT（否则 40401）；
     * 有可用模型 Key 时走模型，无 Key/超时/解析失败时自动降级到确定性规则。
     * 返回结构包含 summary、suggestions、suggestedDepartments、alerts、
     * source（LLM/RULE）与 disclaimer。
     *
     * @param userId 目标患者 sys_user.id
     * @return AI 辅助诊断结果
     */
    @PostMapping("/{userId}/ai-diagnosis")
    public ApiResult<DoctorAiDiagnosisView> diagnose(@PathVariable long userId) {
        return ApiResult.ok(diagnosisService.diagnose(userId));
    }
}
