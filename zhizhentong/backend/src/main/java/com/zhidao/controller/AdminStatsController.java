package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.service.AdminStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端 · 数据图表接口（{@code /api/admin/stats/**}）。
 *
 * <p>权限边界：SecurityConfig 对 {@code /api/admin/**} 统一要求 ADMIN。
 * 五个端点对应管理首页的五块内容：概览卡片、预约趋势折线、科室分布条形、
 * 角色占比饼图、药品统计（使用 Top5 柱状图 + 分类分布饼图）。
 * 前端按接口名一一对应，拼装逻辑留在前端（图表库不同，数据形状需求不同）。
 *
 * <p>返回值里的中文一律不在这里翻译：科室名、分类名来自数据库，
 * 角色名直接用英文枚举。服务端返回展示文案会把多语言、
 * 文案调整都变成后端发版。
 */
@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
public class AdminStatsController {

    private final AdminStatsService statsService;

    /**
     * 概览（需 ADMIN）。
     *
     * <p>{@code hospitalCode} 可选：不传 = 全部院区汇总，传了 = 该院区视角。
     * <b>不是权限参数</b>，只是一个展示口径 —— 谁能调这个接口由
     * {@code SecurityConfig} 的 {@code hasRole("ADMIN")} 决定，
     * 与院区无关（当前设计里管理员是平台级角色，没有归属院区）。
     *
     * @param hospitalCode 院区编码，选填
     * @return 统一响应体，data 为概览数字 {@link AdminStatsService.Overview}
     */
    @GetMapping("/overview")
    public ApiResult<AdminStatsService.Overview> overview(
            @RequestParam(required = false) String hospitalCode) {
        return ApiResult.ok(statsService.overview(hospitalCode));
    }

    /**
     * 近 N 天预约趋势（需 ADMIN）。
     *
     * <p>默认 14 天：一周太短，看不出"周末门诊少"这种规律；
     * 一个月在这个宽度里刻度会挤在一起。days 在 Service 中限制为 1-90。
     *
     * @param days         统计天数，默认 14（Service 收敛为 1-90）
     * @param hospitalCode 院区编码，选填
     * @return 统一响应体，data 为按日趋势点列表（无预约日期补 0）
     */
    @GetMapping("/bookings-trend")
    public ApiResult<List<AdminStatsService.TrendPoint>> bookingsTrend(
            @RequestParam(defaultValue = "14") int days,
            @RequestParam(required = false) String hospitalCode) {
        return ApiResult.ok(statsService.bookingsTrend(days, hospitalCode));
    }

    /**
     * 科室分布 Top8（需 ADMIN）。
     *
     * <p>合并预约科室与病历科室计数，按数量降序取前 8；hospitalCode 可选，
     * 传了只统计该院区。
     *
     * @param hospitalCode 院区编码，选填
     * @return 统一响应体，data 为「科室名 + 数量」列表
     */
    @GetMapping("/departments")
    public ApiResult<List<AdminStatsService.NameValue>> departments(
            @RequestParam(required = false) String hospitalCode) {
        return ApiResult.ok(statsService.departments(hospitalCode));
    }

    /**
     * 用户角色分布（需 ADMIN）。
     *
     * <p>角色分布<b>没有</b> hospitalCode 参数：用户表不记院区。
     * 接一个会被忽略的参数，前端就会以为筛选生效了。口径说明见 Service。
     *
     * @return 统一响应体，data 为「角色枚举 + 用户数」列表
     */
    @GetMapping("/roles")
    public ApiResult<List<AdminStatsService.NameValue>> roles() {
        return ApiResult.ok(statsService.roles());
    }

    /**
     * 药品统计（需 ADMIN）：可选按院区过滤，返回总量、使用 Top5 与分类分布。
     *
     * <p>与其它统计一样，hospitalCode 只是展示口径，不是权限参数；
     * 查询结果自动排除逻辑删除药品。
     *
     * @param hospitalCode 院区编码，选填；不传为全部院区汇总
     * @return 统一响应体，data 为 {@link AdminStatsService.MedicineStats}
     */
    @GetMapping("/medicines")
    public ApiResult<AdminStatsService.MedicineStats> medicines(
            @RequestParam(required = false) String hospitalCode) {
        return ApiResult.ok(statsService.medicineStats(hospitalCode));
    }
}
