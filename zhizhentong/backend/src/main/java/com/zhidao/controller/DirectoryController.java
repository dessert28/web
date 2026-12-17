package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.service.DepartmentService;
import com.zhidao.service.DoctorService;
import com.zhidao.vo.DirectoryDepartmentView;
import com.zhidao.vo.DirectoryDoctorDetailView;
import com.zhidao.vo.DirectoryDoctorView;
import com.zhidao.vo.DirectoryHospitalView;
import com.zhidao.vo.DirectorySlotView;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 公开目录 · 医院 / 科室 / 医生 / 排班号源。
 *
 * <p>只读且公开（SecurityConfig 放行 GET {@code /api/directory/**}）：
 * 未登录用户也应该能先看看医院、科室和医生再决定是否登录预约。
 * 写操作与敏感数据不暴露在此 Controller；公开查询只返回启用数据，
 * 医生不存在/停用时由 Service 抛 40400。
 */
@RestController
@RequestMapping("/api/directory")
@RequiredArgsConstructor
public class DirectoryController {

    private final DepartmentService departmentService;
    private final DoctorService doctorService;

    /**
     * 查询院区目录。
     *
     * <p>权限：公开 GET，无需登录。
     * 返回每个院区的编码、名称、等级、城市，以及启用科室数、启用医生数；无数据返回空列表。
     */
    @GetMapping("/hospitals")
    public ApiResult<List<DirectoryHospitalView>> hospitals() {
        return ApiResult.ok(departmentService.listHospitals());
    }

    /**
     * 查询公开科室列表。
     *
     * <p>权限：公开 GET，无需登录。只返回启用科室，按 sortOrder、id 排序。
     *
     * @param hospitalCode 可选院区编码过滤
     * @param keyword      可选科室名称模糊匹配
     * @return 科室列表（含院区名与启用医生数）
     */
    @GetMapping("/departments")
    public ApiResult<List<DirectoryDepartmentView>> departments(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) String keyword) {
        return ApiResult.ok(departmentService.listPublicDepartments(hospitalCode, keyword));
    }

    /**
     * 查询公开医生列表。
     *
     * <p>权限：公开 GET，无需登录。只返回启用医生，按 id 升序。
     *
     * @param hospitalCode 可选院区编码过滤
     * @param departmentId 可选科室 id 过滤
     * @param keyword      可选关键词，匹配姓名/擅长/职称
     * @return 医生列表
     */
    @GetMapping("/doctors")
    public ApiResult<List<DirectoryDoctorView>> doctors(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) String keyword) {
        return ApiResult.ok(doctorService.listPublicDoctors(hospitalCode, departmentId, keyword));
    }

    /**
     * 查询医生详情与未来排班。
     *
     * <p>权限：公开 GET，无需登录。
     *
     * @param id 医生 id
     * @return 医生资料 + 未来启用排班列表
     * @throws com.zhidao.common.BizException 医生不存在、已删除或已停用时抛 40400“医生不存在”
     */
    @GetMapping("/doctors/{id}")
    public ApiResult<DirectoryDoctorDetailView> doctor(@PathVariable long id) {
        return ApiResult.ok(doctorService.getPublicDoctor(id));
    }

    /**
     * 查询某医生某日的可预约号源。
     *
     * <p>权限：公开 GET，无需登录。只返回启用且剩余号源大于 0 的排班；
     * 历史日期直接返回空列表。
     *
     * @param id   医生 id
     * @param date 可选就诊日期（yyyy-MM-dd），缺省取今天
     * @return 按时间排序（AM 在 PM 前）的号源列表，visitTime 由 08:30/14:00 推导
     * @throws com.zhidao.common.BizException 医生不存在或停用时抛 40400“医生不存在”
     */
    @GetMapping("/doctors/{id}/slots")
    public ApiResult<List<DirectorySlotView>> slots(
            @PathVariable long id,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResult.ok(doctorService.listSlots(id, date));
    }
}
