package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.CareMessageRequest;
import com.zhidao.dto.FollowUpRequest;
import com.zhidao.entity.CareMessage;
import com.zhidao.entity.FollowUpFeedback;
import com.zhidao.entity.FollowUpPlan;
import com.zhidao.service.CareService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 医生端：给接诊窗口内患者创建随访计划、发送消息。 */
@RestController
@RequestMapping("/api/doctor/care/{patientId}")
@RequiredArgsConstructor
public class DoctorCareController {

    private final CareService careService;

    @GetMapping("/followups")
    public ApiResult<List<FollowUpPlan>> followUps(@PathVariable long patientId) {
        return ApiResult.ok(careService.listFollowUpsForDoctor(patientId));
    }

    @PostMapping("/followups")
    public ApiResult<FollowUpPlan> createFollowUp(@PathVariable long patientId,
                                                  @Valid @RequestBody FollowUpRequest req) {
        return ApiResult.ok(careService.createFollowUp(patientId, req));
    }

    @GetMapping("/messages")
    public ApiResult<List<CareMessage>> messages(@PathVariable long patientId) {
        return ApiResult.ok(careService.listMessagesForDoctor(patientId));
    }

    @PostMapping("/messages")
    public ApiResult<CareMessage> send(@PathVariable long patientId,
                                       @Valid @RequestBody CareMessageRequest req) {
        return ApiResult.ok(careService.sendMessage(patientId, req));
    }

    @GetMapping("/feedbacks")
    public ApiResult<List<FollowUpFeedback>> feedbacks(@PathVariable long patientId) {
        return ApiResult.ok(careService.listFeedbacksForDoctor(patientId));
    }
}
