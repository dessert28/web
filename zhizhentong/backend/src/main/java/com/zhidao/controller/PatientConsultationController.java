package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.ConsultationCreateRequest;
import com.zhidao.dto.ConsultationMessageRequest;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.ConsultationService;
import com.zhidao.vo.ConsultationDetailView;
import com.zhidao.vo.ConsultationView;
import com.zhidao.vo.MessageView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 患者端在线咨询。
 *
 * <p>权限边界：路径前缀 {@code /api/patient/**} 已登录即可访问（登录校验由
 * SecurityConfig 完成）；会话归属校验全部基于 {@link CurrentUser#id()}，
 * 不接受任何 userId 参数，避免越权读取或发送他人会话。
 */
@RestController
@RequestMapping("/api/patient/consultations")
@RequiredArgsConstructor
public class PatientConsultationController {

    private final ConsultationService consultationService;

    /**
     * 查询当前患者自己的咨询列表。
     *
     * @return 按更新时间倒序的会话摘要列表（含医生姓名、最后消息、消息数）
     */
    @GetMapping
    public ApiResult<List<ConsultationView>> list() {
        return ApiResult.ok(consultationService.listMine(CurrentUser.id()));
    }

    /**
     * 发起一条新咨询。
     *
     * <p>入参经 {@code @Valid} 校验；医生不存在/停用返回 40400，成功时创建
     * OPEN 会话并写入首条患者消息。
     *
     * @param request 医生 id、标题与可选症状描述
     * @return 包含新会话 id 的对象 {@code {id}}
     */
    @PostMapping
    public ApiResult<Map<String, Object>> create(
            @Valid @RequestBody ConsultationCreateRequest request) {
        long id = consultationService.create(CurrentUser.id(), request);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 查询当前患者某条咨询的详情与完整消息列表。
     *
     * @param id 咨询 id
     * @return 会话详情；不属于当前患者时按 40400 处理
     */
    @GetMapping("/{id}")
    public ApiResult<ConsultationDetailView> detail(@PathVariable long id) {
        return ApiResult.ok(consultationService.detailMine(CurrentUser.id(), id));
    }

    /**
     * 患者向自己的会话发送消息。
     *
     * <p>入参经 {@code @Valid} 校验；归属不符返回 40400，会话已关闭返回 40900。
     *
     * @param id      咨询 id
     * @param request 消息内容（非空、最长 2000 字符）
     * @return 新写入的消息视图（含 id）
     */
    @PostMapping("/{id}/messages")
    public ApiResult<MessageView> sendMessage(
            @PathVariable long id,
            @Valid @RequestBody ConsultationMessageRequest request) {
        return ApiResult.ok(consultationService.sendPatientMessage(CurrentUser.id(), id, request));
    }
}
