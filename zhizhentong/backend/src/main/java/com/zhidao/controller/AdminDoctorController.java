package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.DoctorRequest;
import com.zhidao.dto.DoctorScheduleRequest;
import com.zhidao.service.DoctorService;
import com.zhidao.vo.AdminDoctorScheduleView;
import com.zhidao.vo.AdminDoctorView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 管理端 · 医生资料与排班接口。
 *
 * <p>类级前缀取 {@code /api/admin} 而不是 {@code /api/admin/doctors}：
 * 排班更新/删除的路径是 {@code /api/admin/doctor-schedules/{id}}，
 * 不挂在某个医生下面（与 AdminHospitalController 处理地点的方式一致）。
 * 权限：所有端点位于 {@code /api/admin/**}，由 SecurityConfig 统一要求 ADMIN。
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminDoctorController {

    private final DoctorService doctorService;

    /**
     * 分页查询医生（含停用）。
     *
     * <p>权限：ADMIN。支持院区编码、科室 id、关键词（姓名/擅长/职称）过滤；
     * 按 id 倒序，page 从 1 开始，size 上限 100。
     *
     * @param hospitalCode 可选院区编码
     * @param departmentId 可选科室 id
     * @param keyword      可选关键词
     * @param page         页码，默认 1
     * @param size         每页条数，默认 20
     * @return 分页医生视图（含 hospitalName / departmentName）
     */
    @GetMapping("/doctors")
    public ApiResult<PageResult<AdminDoctorView>> page(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(doctorService.page(hospitalCode, departmentId, keyword, page, size));
    }

    /**
     * 新建医生资料。
     *
     * <p>权限：ADMIN。请求体经 {@code @Valid} 校验；Service 额外校验院区存在、
     * 科室存在且属于该院区、userId（若传）存在且角色为 DOCTOR，不符合返回 40000。
     *
     * @param req 医生创建请求
     * @return 新医生 id（统一包装在 {@code data.id}）
     */
    @PostMapping("/doctors")
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody DoctorRequest req) {
        Long id = doctorService.create(req);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 更新医生资料。
     *
     * <p>权限：ADMIN。请求体经 {@code @Valid} 校验；医生不存在返回 40400，
     * 院区/科室/绑定账号校验失败返回 40000。
     *
     * @param id  医生 id
     * @param req 医生更新请求
     * @return 空响应
     */
    @PutMapping("/doctors/{id}")
    public ApiResult<Void> update(@PathVariable long id,
                                  @Valid @RequestBody DoctorRequest req) {
        doctorService.update(id, req);
        return ApiResult.ok();
    }

    /**
     * 删除医生，并连带逻辑删除其排班。
     *
     * <p>权限：ADMIN。医生不存在返回 40400；删除后历史预约单仍保留医生姓名快照。
     *
     * @param id 医生 id
     * @return 空响应
     */
    @DeleteMapping("/doctors/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        doctorService.delete(id);
        return ApiResult.ok();
    }

    /**
     * 查询某医生的全部排班（含停用）。
     *
     * <p>权限：ADMIN。按 workDate、period 升序返回；医生不存在返回 40400。
     *
     * @param id 医生 id
     * @return 排班列表
     */
    @GetMapping("/doctors/{id}/schedules")
    public ApiResult<List<AdminDoctorScheduleView>> schedules(@PathVariable long id) {
        return ApiResult.ok(doctorService.listSchedules(id));
    }

    /**
     * 为指定医生新建排班。
     *
     * <p>权限：ADMIN。路径中的医生 id 是唯一事实来源：即使请求体 doctorId 与路径不同
     * 也以路径为准，避免写到其他医生名下。请求体经 {@code @Valid} 校验，Service 校验
     * 医生存在、period 仅 AM/PM、remainingSlots <= totalSlots（否则 40000）。
     *
     * @param id  医生 id（路径参数）
     * @param req 排班创建请求
     * @return 新排班 id（统一包装在 {@code data.id}）
     */
    @PostMapping("/doctors/{id}/schedules")
    public ApiResult<Map<String, Object>> createSchedule(
            @PathVariable long id,
            @Valid @RequestBody DoctorScheduleRequest req) {
        // 路径里的医生 id 是唯一事实来源，避免路径与请求体不一致时写到别人名下
        DoctorScheduleRequest normalized = new DoctorScheduleRequest(
                id, req.workDate(), req.period(),
                req.totalSlots(), req.remainingSlots(), req.enabled());
        Long scheduleId = doctorService.createSchedule(normalized);
        return ApiResult.ok(Map.of("id", scheduleId));
    }

    /**
     * 更新排班。
     *
     * <p>权限：ADMIN。请求体经 {@code @Valid} 校验；排班不存在返回 40400，
     * 医生不存在/时段非法/剩余号源大于总号源返回 40000 或 40400。
     *
     * @param id  排班 id
     * @param req 排班更新请求
     * @return 空响应
     */
    @PutMapping("/doctor-schedules/{id}")
    public ApiResult<Void> updateSchedule(@PathVariable long id,
                                          @Valid @RequestBody DoctorScheduleRequest req) {
        doctorService.updateSchedule(id, req);
        return ApiResult.ok();
    }

    /**
     * 逻辑删除排班。
     *
     * <p>权限：ADMIN。排班不存在返回 40400。
     *
     * @param id 排班 id
     * @return 空响应
     */
    @DeleteMapping("/doctor-schedules/{id}")
    public ApiResult<Void> deleteSchedule(@PathVariable long id) {
        doctorService.deleteSchedule(id);
        return ApiResult.ok();
    }
}
