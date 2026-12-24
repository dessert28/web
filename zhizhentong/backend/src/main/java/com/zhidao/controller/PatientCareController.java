package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.FollowUpFeedbackRequest;
import com.zhidao.dto.PatientReplyRequest;
import com.zhidao.entity.CareMessage;
import com.zhidao.entity.FollowUpFeedback;
import com.zhidao.entity.FollowUpPlan;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.CareService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 患者端：查看随访计划、标记完成、查看与回复医生消息。 */
@RestController
@RequestMapping("/api/patient/care")
@RequiredArgsConstructor
public class PatientCareController {

    private final CareService careService;

    @GetMapping("/followups")
    public ApiResult<List<FollowUpPlan>> followUps() {
        return ApiResult.ok(careService.listPatientFollowUps(CurrentUser.id()));
    }

    @PostMapping("/followups/{id}/done")
    public ApiResult<FollowUpPlan> done(@PathVariable long id) {
        return ApiResult.ok(careService.completeFollowUp(CurrentUser.id(), id));
    }

    /** 回填随访结果（症状变化/用药情况/是否复查/自测指标快照） */
    @PostMapping("/followups/{id}/feedback")
    public ApiResult<FollowUpFeedback> feedback(@PathVariable long id,
                                                @Valid @RequestBody FollowUpFeedbackRequest req) {
        return ApiResult.ok(careService.submitFeedback(CurrentUser.id(), id, req));
    }

    @GetMapping("/feedbacks")
    public ApiResult<List<FollowUpFeedback>> feedbacks() {
        return ApiResult.ok(careService.listFeedbacksForPatient(CurrentUser.id()));
    }

    @GetMapping("/messages")
    public ApiResult<List<CareMessage>> messages() {
        return ApiResult.ok(careService.listPatientMessages(CurrentUser.id()));
    }

    @PostMapping("/messages")
    public ApiResult<CareMessage> reply(@Valid @RequestBody PatientReplyRequest req) {
        return ApiResult.ok(careService.reply(CurrentUser.id(), req));
    }
}
