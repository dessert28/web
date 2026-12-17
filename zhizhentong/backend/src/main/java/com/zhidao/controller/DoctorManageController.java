package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.DoctorBookingStatusRequest;
import com.zhidao.dto.DoctorRecordRequest;
import com.zhidao.service.DoctorPatientService;
import com.zhidao.service.DoctorRecordService;
import com.zhidao.vo.DoctorBookingView;
import com.zhidao.vo.DoctorRecordView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 医生端患者信息管理：病历记录与预约信息。
 *
 * <p>与 DoctorWorkbenchController 共享 {@code /api/doctor/patients} 前缀但
 * 映射路径不同，互不影响；权限仍由 SecurityConfig 的
 * {@code /api/doctor/patients/** -> hasAnyRole("DOCTOR","ADMIN")} 掌控，
 * 未登录 401、患者 403。所有操作均校验目标 userId 是 PATIENT，防止拿医生/
 * 管理员账号 id 越权操作。
 */
@RestController
@RequestMapping("/api/doctor/patients")
@RequiredArgsConstructor
public class DoctorManageController {

    private final DoctorRecordService doctorRecordService;
    private final DoctorPatientService doctorPatientService;

    /**
     * 为指定患者补录一条就诊记录。
     *
     * <p>入参经 {@code @Valid} 校验；路径 userId 由 Service 校验必须是
     * PATIENT（否则 40401）。写入的 medical_record.source 固定为 DOCTOR，
     * ocrText 仅接受脱敏后文本。
     *
     * @param userId  目标患者 sys_user.id
     * @param request 就诊日期、院区、科室、诊断摘要与可选脱敏原文
     * @return 包含新记录 id 的对象 {@code {id}}
     */
    @PostMapping("/{userId}/records")
    public ApiResult<Map<String, Object>> createRecord(
            @PathVariable long userId,
            @Valid @RequestBody DoctorRecordRequest request) {
        long id = doctorRecordService.createRecord(userId, request);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 分页查看患者全部病历记录（不受详情页最近 10 条限制）。
     *
     * @param userId 目标患者 sys_user.id
     * @param page   页码，默认 1
     * @param size   每页条数，默认 20，最大 100
     * @return 按就诊日期倒序的病历分页结果
     */
    @GetMapping("/{userId}/records")
    public ApiResult<PageResult<DoctorRecordView>> listRecords(
            @PathVariable long userId,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(doctorRecordService.list(userId, page, size));
    }

    /**
     * 修改患者的一条病历记录。
     *
     * @param userId   目标患者 sys_user.id
     * @param recordId 病历记录 id
     * @param request  就诊日期、院区、科室、诊断摘要与脱敏原文
     * @return 空成功响应；记录不存在或不属于该患者时 40402
     */
    @PutMapping("/{userId}/records/{recordId}")
    public ApiResult<Void> updateRecord(
            @PathVariable long userId,
            @PathVariable long recordId,
            @Valid @RequestBody DoctorRecordRequest request) {
        doctorRecordService.update(userId, recordId, request);
        return ApiResult.ok();
    }

    /**
     * 逻辑删除患者的一条病历记录。
     *
     * @param userId   目标患者 sys_user.id
     * @param recordId 病历记录 id
     * @return 空成功响应；记录不存在或不属于该患者时 40402
     */
    @DeleteMapping("/{userId}/records/{recordId}")
    public ApiResult<Void> deleteRecord(
            @PathVariable long userId,
            @PathVariable long recordId) {
        doctorRecordService.delete(userId, recordId);
        return ApiResult.ok();
    }

    /**
     * 分页查看患者全部预约记录，可按状态筛选。
     *
     * @param userId 目标患者 sys_user.id
     * @param status 可选状态：CREATED / CONFIRMED / COMPLETED / CANCELLED
     * @param page   页码，默认 1
     * @param size   每页条数，默认 20，最大 100
     * @return 按就诊时间倒序的预约分页结果
     */
    @GetMapping("/{userId}/bookings")
    public ApiResult<PageResult<DoctorBookingView>> listBookings(
            @PathVariable long userId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(doctorPatientService.bookings(userId, status, page, size));
    }

    /**
     * 医生/管理员变更患者预约状态（确认 / 完成 / 取消）。
     *
     * @param userId   目标患者 sys_user.id
     * @param bookingId 预约单 id
     * @param request  目标状态（CONFIRMED / COMPLETED / CANCELLED）
     * @return 空成功响应；非法迁移 40901，院方取消失败 40902
     */
    @PostMapping("/{userId}/bookings/{bookingId}/status")
    public ApiResult<Void> changeBookingStatus(
            @PathVariable long userId,
            @PathVariable long bookingId,
            @Valid @RequestBody DoctorBookingStatusRequest request) {
        doctorPatientService.changeBookingStatus(userId, bookingId, request.status());
        return ApiResult.ok();
    }
}
