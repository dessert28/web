package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.HisCredentialRequest;
import com.zhidao.dto.HisCredentialUpdateRequest;
import com.zhidao.entity.AccessAudit;
import com.zhidao.entity.HisPushBatch;
import com.zhidao.service.AdminHisService;
import com.zhidao.vo.HisCredentialView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理端 · HIS 接入运维接口。
 *
 * <p>权限前缀 /api/admin/** 要求 ADMIN；院区管理员只能操作绑定院区。
 */
@RestController
@RequestMapping("/api/admin/his")
@RequiredArgsConstructor
public class AdminHisController {

    private final AdminHisService hisService;

    @GetMapping("/credentials")
    public ApiResult<List<HisCredentialView>> credentials() {
        return ApiResult.ok(hisService.listCredentials());
    }

    @PostMapping("/credentials")
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody HisCredentialRequest req) {
        var created = hisService.create(req);
        return ApiResult.ok(Map.of(
                "credential", created.credential(),
                "appSecret", created.appSecret()));
    }

    @PatchMapping("/credentials/{id}")
    public ApiResult<HisCredentialView> update(@PathVariable long id,
                                               @Valid @RequestBody HisCredentialUpdateRequest req) {
        return ApiResult.ok(hisService.update(id, req));
    }

    @PostMapping("/credentials/{id}/rotate")
    public ApiResult<Map<String, String>> rotate(@PathVariable long id) {
        return ApiResult.ok(Map.of("appSecret", hisService.rotateSecret(id)));
    }

    @DeleteMapping("/credentials/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        hisService.delete(id);
        return ApiResult.ok();
    }

    @GetMapping("/pushes")
    public ApiResult<List<HisPushBatch>> pushes(@RequestParam(defaultValue = "100") int limit) {
        return ApiResult.ok(hisService.listPushes(limit));
    }

    @GetMapping("/access-audits")
    public ApiResult<List<AccessAudit>> audits(@RequestParam(defaultValue = "100") int limit) {
        return ApiResult.ok(hisService.listAudits(limit));
    }
}
