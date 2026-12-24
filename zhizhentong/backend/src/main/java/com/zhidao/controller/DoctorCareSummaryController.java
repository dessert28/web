package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.FollowUpSummaryRequest;
import com.zhidao.service.CareSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 医生/管理员：随访反馈摘要（不落库，仅归纳入参反馈）。 */
@RestController
@RequestMapping("/api/doctor/care")
@RequiredArgsConstructor
public class DoctorCareSummaryController {

    private final CareSummaryService summaryService;

    @PostMapping("/followup-summary")
    public ApiResult<CareSummaryService.FollowUpSummaryResult> summarize(
            @RequestBody(required = false) FollowUpSummaryRequest request) {
        return ApiResult.ok(summaryService.summarize(request));
    }
}
