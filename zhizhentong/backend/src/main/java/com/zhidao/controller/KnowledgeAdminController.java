package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.KnowledgeDocRequest;
import com.zhidao.service.KnowledgeService;
import com.zhidao.vo.KnowledgeDocView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 院方知识库运营接口。
 *
 * <p>路径前缀 {@code /api/admin/knowledge/**} 由 {@link com.zhidao.config.SecurityConfig}
 * 按 {@code hasRole("ADMIN")} 统一拦截：未登录返回 401，普通患者返回 403，
 * 只有院方管理员可以管理知识库文档与重建检索索引。
 */
@RestController
@RequestMapping("/api/admin/knowledge")
@RequiredArgsConstructor
public class KnowledgeAdminController {

    private final KnowledgeService knowledgeService;

    /** 重建索引请求体（可选） */
    public record ReindexRequest(String scope, String hospitalCode) {
    }

    @GetMapping("/documents")
    public ApiResult<PageResult<KnowledgeDocView>> documents(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String docType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(knowledgeService.page(
                hospitalCode, department, docType, status, keyword, page, size));
    }

    @GetMapping("/documents/{id}")
    public ApiResult<KnowledgeDocView> detail(@PathVariable long id) {
        return ApiResult.ok(knowledgeService.getById(id));
    }

    @PostMapping("/documents")
    public ApiResult<KnowledgeDocView> create(@Valid @RequestBody KnowledgeDocRequest request) {
        return ApiResult.ok(knowledgeService.create(request));
    }

    @PutMapping("/documents/{id}")
    public ApiResult<KnowledgeDocView> update(
            @PathVariable long id,
            @Valid @RequestBody KnowledgeDocRequest request) {
        return ApiResult.ok(knowledgeService.update(id, request));
    }

    @DeleteMapping("/documents/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        knowledgeService.delete(id);
        return ApiResult.ok();
    }

    @PostMapping("/reindex")
    public ApiResult<Map<String, Object>> reindex(
            @RequestBody(required = false) ReindexRequest request) {
        String scope = request != null ? request.scope() : null;
        String hospitalCode = request != null ? request.hospitalCode() : null;
        return ApiResult.ok(knowledgeService.reindex(scope, hospitalCode));
    }
}
