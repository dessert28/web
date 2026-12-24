package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.SelfMetricRequest;
import com.zhidao.entity.SelfMetric;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.SelfMetricService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 患者自测指标（当前成员）。 */
@RestController
@RequestMapping("/api/patient/metrics")
@RequiredArgsConstructor
public class SelfMetricController {

    private final SelfMetricService service;

    @GetMapping
    public ApiResult<List<SelfMetric>> list() {
        return ApiResult.ok(service.list(CurrentUser.id()));
    }

    @PostMapping
    public ApiResult<SelfMetric> create(@Valid @RequestBody SelfMetricRequest req) {
        return ApiResult.ok(service.create(CurrentUser.id(), req));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        service.delete(CurrentUser.id(), id);
        return ApiResult.ok();
    }
}
