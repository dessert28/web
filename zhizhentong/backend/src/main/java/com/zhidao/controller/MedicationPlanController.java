package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.MedicationPlanRequest;
import com.zhidao.entity.MedicationPlan;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.MedicationPlanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 患者用药计划 CRUD（当前登录用户本人）。 */
@RestController
@RequestMapping("/api/patient/medications")
@RequiredArgsConstructor
public class MedicationPlanController {

    private final MedicationPlanService service;

    @GetMapping
    public ApiResult<List<MedicationPlan>> list() {
        return ApiResult.ok(service.list(CurrentUser.id()));
    }

    @PostMapping
    public ApiResult<MedicationPlan> create(@Valid @RequestBody MedicationPlanRequest req) {
        return ApiResult.ok(service.create(CurrentUser.id(), req));
    }

    @PutMapping("/{id}")
    public ApiResult<MedicationPlan> update(@PathVariable long id,
                                            @Valid @RequestBody MedicationPlanRequest req) {
        return ApiResult.ok(service.update(CurrentUser.id(), id, req));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        service.delete(CurrentUser.id(), id);
        return ApiResult.ok();
    }
}
