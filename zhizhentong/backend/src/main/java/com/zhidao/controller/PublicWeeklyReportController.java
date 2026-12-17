package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.service.WeeklyReportService;
import com.zhidao.vo.WeeklyReportView;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 公开 · 已发布医院周报接口（{@code GET /api/weekly-reports}）。
 *
 * <p>权限边界：SecurityConfig 已对 {@code GET /api/weekly-reports} 及
 * {@code /api/weekly-reports/**} 配置 permitAll，未登录/匿名也可访问。
 * 因此返回内容必须严格限定为 {@code PUBLISHED} 状态，草稿与已提交未发布的周报
 * 不可见（由 {@link WeeklyReportService#listPublished} 固定过滤）。
 */
@RestController
@RequestMapping("/api/weekly-reports")
@RequiredArgsConstructor
public class PublicWeeklyReportController {

    private final WeeklyReportService weeklyReportService;

    /**
     * 查询已发布周报列表（公开，无需登录）。
     *
     * @param hospitalCode 院区编码精确筛选，选填
     * @param limit        最多返回条数，默认 20（Service 收敛到 1-100）
     * @return 统一响应体，data 为按周起始日期倒序的已发布周报视图列表（不含草稿/已提交）
     */
    @GetMapping
    public ApiResult<List<WeeklyReportView>> list(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(defaultValue = "20") int limit) {
        return ApiResult.ok(weeklyReportService.listPublished(hospitalCode, limit));
    }
}
