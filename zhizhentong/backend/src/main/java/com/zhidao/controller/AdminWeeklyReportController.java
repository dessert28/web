package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.WeeklyReportRequest;
import com.zhidao.service.WeeklyReportService;
import com.zhidao.vo.WeeklyReportView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 管理端 · 周报管理接口（{@code /api/admin/weekly-reports}）。
 *
 * <p>权限边界：SecurityConfig 对 {@code /api/admin/**} 统一要求 ADMIN，
 * 未登录 401、非管理员 403。可查看全部状态（DRAFT / SUBMITTED / PUBLISHED），
 * 并可通过 PUT 更新 status=PUBLISHED 发布。请求体由 {@code @Valid} 校验，
 * 日期顺序/状态合法性与异常码由 {@link WeeklyReportService} 处理。
 */
@RestController
@RequestMapping("/api/admin/weekly-reports")
@RequiredArgsConstructor
public class AdminWeeklyReportController {

    private final WeeklyReportService weeklyReportService;

    /**
     * 分页查询周报（需 ADMIN，返回全部状态）。
     *
     * @param hospitalCode 院区编码精确筛选，选填
     * @param status       状态筛选（DRAFT/SUBMITTED/PUBLISHED），选填；非法值返回 400（40000）
     * @param keyword      标题或正文模糊关键词，选填
     * @param page         页码，默认 1（Service 收敛为 >=1）
     * @param size         每页条数，默认 20（Service 收敛为 1-100）
     * @return 统一响应体，data 为周报分页结果 {@link PageResult}
     */
    @GetMapping
    public ApiResult<PageResult<WeeklyReportView>> page(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(weeklyReportService.page(hospitalCode, status, keyword, page, size));
    }

    /**
     * 新建周报（需 ADMIN）。
     *
     * <p>入参经 {@code @Valid} 校验：title/content 必填，weekStart/weekEnd 必填；
     * 服务层再校验 weekEnd >= weekStart 与状态合法（否则 40000）。status 缺省 DRAFT。
     *
     * @param req 周报创建请求体
     * @return 统一响应体，data 为 {@code {"id": 新周报主键}}
     */
    @PostMapping
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody WeeklyReportRequest req) {
        Long id = weeklyReportService.create(req);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 更新周报 / 流转状态（需 ADMIN）。
     *
     * <p>入参经 {@code @Valid} 校验；周报不存在返回 404（40400），
     * 日期顺序非法、状态非法或必填为空返回 400（40000）。
     * 传入 status=PUBLISHED 即发布到公开列表；未传 status 保留原状态。
     *
     * @param id  周报主键
     * @param req 周报更新请求体
     * @return 空数据成功响应
     */
    @PutMapping("/{id}")
    public ApiResult<Void> update(@PathVariable long id,
                                  @Valid @RequestBody WeeklyReportRequest req) {
        weeklyReportService.update(id, req);
        return ApiResult.ok();
    }

    /**
     * 删除周报（需 ADMIN，逻辑删除）。
     *
     * <p>周报不存在返回 404（40400）；已发布周报删除后也会从公开列表消失。
     *
     * @param id 周报主键
     * @return 空数据成功响应
     */
    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        weeklyReportService.delete(id);
        return ApiResult.ok();
    }
}
