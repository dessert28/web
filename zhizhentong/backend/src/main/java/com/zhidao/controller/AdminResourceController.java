package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.ResourceRequest;
import com.zhidao.service.PublicServiceService;
import com.zhidao.vo.SharedResourceView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 管理端 · 院内公共资源接口。
 *
 * <p><b>权限边界</b>：位于 {@code /api/admin/resources} 下，由
 * {@code SecurityConfig} 的 {@code /api/admin/** -> hasRole("ADMIN")}
 * 统一拦截：未登录 401、非管理员 403。前端页面隐藏入口不构成权限控制。
 *
 * <p><b>数据口径</b>：管理端分页返回启用与停用两种状态的全部资源；
 * 与患者端公开接口（只返回 enabled=true）共用同一 Service 与视图。
 */
@RestController
@RequestMapping("/api/admin/resources")
@RequiredArgsConstructor
public class AdminResourceController {

    /** 公共资源业务服务（含管理端 CRUD） */
    private final PublicServiceService service;

    /**
     * 管理端公共资源分页列表。
     *
     * <p>需要 ADMIN。支持按院区、资源类型、关键词筛选；page 从 1 开始，
     * size 默认 20 并由 Service 夹到 1..100；结果按 id 倒序。
     *
     * @param hospitalCode 院区编码，可空
     * @param resourceType 资源类型，可空
     * @param keyword      标题 / 简介关键词，可空
     * @param page         页码，默认 1
     * @param size         每页条数，默认 20
     * @return 分页结果（含启用 / 停用全部状态）
     */
    @GetMapping
    public ApiResult<PageResult<SharedResourceView>> page(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(service.pageResources(hospitalCode, resourceType, keyword, page, size));
    }

    /**
     * 新建公共资源。
     *
     * <p>需要 ADMIN。请求体经 {@code @Valid} 校验（标题、类型非空及长度限制，
     * 失败返回 400 / 40001）；院区编码非空与类型大写归一化在 Service 中处理。
     * {@code enabled} 为 null 时默认启用。
     *
     * @param req 资源请求体
     * @return 新建资源 id（{@code {"id": ...}}）
     */
    @PostMapping
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody ResourceRequest req) {
        return ApiResult.ok(Map.of("id", service.createResource(req)));
    }

    /**
     * 更新公共资源。
     *
     * <p>需要 ADMIN。路径 id 指定资源；请求体经 {@code @Valid} 校验。
     * 资源不存在返回 40401（404）；{@code enabled} 为 null 时保留原状态。
     *
     * @param id  资源 id
     * @param req 资源请求体
     * @return 空成功响应
     */
    @PutMapping("/{id}")
    public ApiResult<Void> update(@PathVariable long id, @Valid @RequestBody ResourceRequest req) {
        service.updateResource(id, req);
        return ApiResult.ok();
    }

    /**
     * 删除公共资源（逻辑删除）。
     *
     * <p>需要 ADMIN。资源不存在返回 40401（404）；删除后患者端与管理端
     * 列表均不再展示该记录，数据行保留用于追溯。
     *
     * @param id 资源 id
     * @return 空成功响应
     */
    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        service.deleteResource(id);
        return ApiResult.ok();
    }
}
