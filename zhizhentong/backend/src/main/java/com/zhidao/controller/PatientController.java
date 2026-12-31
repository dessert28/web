package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.entity.PatientProfile;
import com.zhidao.dto.NewRecordRequest;
import com.zhidao.dto.ProfileUpdateRequest;
import com.zhidao.observability.ClientIp;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.DoctorBriefService;
import com.zhidao.service.PatientService;
import com.zhidao.vo.BriefShareItem;
import com.zhidao.vo.BriefTokenItem;
import com.zhidao.vo.BriefTokenView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 患者档案与跨院就诊记录。
 *
 * <p>注意：<b>所有方法都不接受 userId 参数</b>。
 * 身份只来自 {@link CurrentUser#id()}，即经过签名校验的令牌。
 * 这是防 IDOR（越权访问）最基本的做法，也是最容易被写成
 * {@code @RequestParam Long userId} 的地方。
 */
@RestController
@RequestMapping("/api/patient")
@RequiredArgsConstructor
public class PatientController {

    private final PatientService patientService;
    private final DoctorBriefService doctorBriefService;

    /** 档案 + 推算年龄。年龄由服务端算，避免各客户端各算一遍标准不一 */
    @GetMapping("/profile")
    public ApiResult<Map<String, Object>> profile() {
        long userId = CurrentUser.id();
        PatientProfile p = patientService.getProfile(userId);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", p.getUserId());
        data.put("birthYear", p.getBirthYear());
        data.put("age", patientService.ageOf(p));
        data.put("gender", p.getGender());
        // 存的是 JSON 串，接口给的是数组 —— 调用方不该关心我们的存储格式
        data.put("allergies", patientService.parseJsonList(p.getAllergyJson()));
        data.put("chronics", patientService.parseJsonList(p.getChronicJson()));
        // 在用的药。前端拿它做「跨院用药冲突提示」的输入 ——
        // 只提示不判断：我们不知道剂量、疗程、为什么要开（docs/08 §1）
        data.put("medications", patientService.parseJsonList(p.getMedicationJson()));
        return ApiResult.ok(data);
    }

    @PutMapping("/profile")
    public ApiResult<Map<String, Object>> updateProfile(@Valid @RequestBody ProfileUpdateRequest req) {
        patientService.updateProfile(CurrentUser.id(), req);
        return profile();
    }

    /**
     * 跨院时间轴。
     *
     * <p>返回 {@code records} 与 {@code byHospital} 两份：
     * 时间轴要按时间排，图例要按院区分组，
     * 让前端自己再分一次组等于把同一个逻辑写两遍。
     */
    @GetMapping("/records")
    public ApiResult<Map<String, Object>> records() {
        long userId = CurrentUser.id();
        List<MedicalRecord> list = patientService.listRecords(userId);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", list.size());
        data.put("records", list);
        data.put("byHospital", patientService.groupByHospital(userId));
        return ApiResult.ok(data);
    }

    /**
     * 新增就诊记录。
     *
     * <p>请求体里的 {@code ocrText} 是**脱敏后**的正文 ——
     * 前端在浏览器里 redact() 之后才发，原文留在 IndexedDB。
     * 这个接口因此不需要也不应该接收任何未脱敏内容。
     */
    @PostMapping("/records")
    public ApiResult<MedicalRecord> addRecord(@Valid @RequestBody NewRecordRequest req) {
        return ApiResult.ok(patientService.addRecord(CurrentUser.id(), req));
    }

    public record BriefTokenIssueRequest(Long bookingId) {
    }

    /**
     * 签发医生端一次性看诊摘要分享令牌（24 小时有效、首次查阅即作废）。
     * 可选关联预约单：有效期取 min(now+24h, visitTime+24h)。
     */
    @PostMapping("/brief-token")
    public ApiResult<BriefTokenView> issueBriefToken(
            @RequestBody(required = false) BriefTokenIssueRequest body,
            HttpServletRequest request) {
        long userId = CurrentUser.id();
        Long bookingId = body == null ? null : body.bookingId();
        return ApiResult.ok(doctorBriefService.issueTokenForCurrent(
                userId, bookingId, ClientIp.of(request, false)));
    }

    /** 当前成员有效（未使用/未撤销/未过期）的分享令牌列表。 */
    @GetMapping("/brief-tokens")
    public ApiResult<List<BriefTokenItem>> listBriefTokens() {
        return ApiResult.ok(doctorBriefService.listTokens(CurrentUser.id()));
    }

    /** 撤销当前成员的一条分享令牌。 */
    @DeleteMapping("/brief-tokens/{id}")
    public ApiResult<Void> revokeBriefToken(@PathVariable long id) {
        doctorBriefService.revokeToken(CurrentUser.id(), id);
        return ApiResult.ok();
    }

    /* ==================== 兼容参考前端 SummaryPage 的一次性摘要分享端点 ==================== */

    /**
     * 签发一次性摘要分享链接（兼容 {@code POST /api/patient/brief-shares}）。
     * 请求体可省略或为 {@code {"bookingId": 123}}；响应含 id/token/sharePath/expiresAt。
     */
    @PostMapping("/brief-shares")
    public ApiResult<BriefTokenView> createBriefShare(
            @RequestBody(required = false) BriefTokenIssueRequest body,
            HttpServletRequest request) {
        long userId = CurrentUser.id();
        Long bookingId = body == null ? null : body.bookingId();
        return ApiResult.ok(doctorBriefService.issueTokenForCurrent(
                userId, bookingId, ClientIp.of(request, false)));
    }

    /** 当前成员范围内全部分享记录（含已使用/已撤销/已过期）。 */
    @GetMapping("/brief-shares")
    public ApiResult<List<BriefShareItem>> listBriefShares() {
        return ApiResult.ok(doctorBriefService.listShares(CurrentUser.id()));
    }

    /** 撤销当前成员的一条分享记录。 */
    @DeleteMapping("/brief-shares/{id}")
    public ApiResult<Void> revokeBriefShare(@PathVariable long id) {
        doctorBriefService.revokeToken(CurrentUser.id(), id);
        return ApiResult.ok();
    }
}
