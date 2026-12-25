package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.service.AdminScope;
import com.zhidao.service.AdminScopeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 管理端 · 当前管理员的院区范围。
 *
 * <p>只用于前端隐藏无权菜单/按钮（体验层）。真正的权限仍由各 Service
 * 通过 {@link AdminScopeService} 校验，手改 URL 或直接发请求一样会被 403。
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminScopeController {

    private final AdminScopeService scopeService;

    @GetMapping("/scope")
    public ApiResult<Map<String, Object>> scope() {
        AdminScope scope = scopeService.current();
        return ApiResult.ok(Map.of(
                "platform", scope.platform(),
                "hospitalCodes", scope.hospitalCodes()));
    }
}
