package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.ConsultationMessageRequest;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.ConsultationService;
import com.zhidao.vo.ConsultationDetailView;
import com.zhidao.vo.ConsultationView;
import com.zhidao.vo.MessageView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 医生 / 管理员端在线咨询。
 *
 * <p>权限边界：路径前缀 {@code /api/doctor/consultations/**} 由
 * SecurityConfig 要求 {@code hasAnyRole("DOCTOR","ADMIN")}，未登录 401、
 * 患者 403。课程演示口径下医生端可查看全部咨询，不按 doctor 绑定强过滤。
 */
@RestController
@RequestMapping("/api/doctor/consultations")
@RequiredArgsConstructor
public class DoctorConsultationController {

    private final ConsultationService consultationService;

    /**
     * 分页查询全部咨询，可按状态与关键词筛选。
     *
     * @param status  可选，OPEN / CLOSED；非法值由 Service 抛 40001
     * @param keyword 可选，匹配标题或症状描述
     * @param page    页码，从 1 开始
     * @param size    每页条数，Service 会限制在 1..100
     * @return 分页后的会话摘要列表
     */
    @GetMapping
    public ApiResult<PageResult<ConsultationView>> page(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(consultationService.pageForStaff(status, keyword, page, size));
    }

    /**
     * 查看任意会话详情与完整消息列表。
     *
     * @param id 咨询 id
     * @return 会话详情；不存在时返回 40400
     */
    @GetMapping("/{id}")
    public ApiResult<ConsultationDetailView> detail(@PathVariable long id) {
        return ApiResult.ok(consultationService.detailForStaff(id));
    }

    /**
     * 医生/管理员回复会话。
     *
     * <p>入参经 {@code @Valid} 校验；会话不存在 40400，已关闭 40900；
     * senderRole 由 Service 依据当前登录账号角色写入 DOCTOR 或 ADMIN。
     *
     * @param id      咨询 id
     * @param request 回复内容（非空、最长 2000 字符）
     * @return 新写入的消息视图
     */
    @PostMapping("/{id}/messages")
    public ApiResult<MessageView> reply(
            @PathVariable long id,
            @Valid @RequestBody ConsultationMessageRequest request) {
        return ApiResult.ok(consultationService.replyByStaff(CurrentUser.id(), id, request));
    }

    /**
     * 关闭会话。
     *
     * <p>仅医生/管理员可调用（由 SecurityConfig 拦截）；关闭后双方均不能再
     * 发送消息。重复关闭保持幂等，会话不存在返回 40400。
     *
     * @param id 咨询 id
     * @return 空成功响应
     */
    @PostMapping("/{id}/close")
    public ApiResult<Void> close(@PathVariable long id) {
        consultationService.close(id);
        return ApiResult.ok();
    }
}
