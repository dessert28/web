package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.MedicationCheckRequest;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.MedicationCheckService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 用药/过敏文字核对（当前成员档案上下文）。 */
@RestController
@RequestMapping("/api/patient")
@RequiredArgsConstructor
public class MedicationCheckController {

    private final MedicationCheckService service;

    @PostMapping("/medication-check")
    public ApiResult<Map<String, Object>> check(@Valid @RequestBody MedicationCheckRequest req) {
        return ApiResult.ok(service.check(CurrentUser.id(), req));
    }
}
