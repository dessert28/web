package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.observability.ClientIp;
import com.zhidao.service.DoctorBriefService;
import com.zhidao.vo.DoctorBriefView;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 医生端「预问诊摘要」接口。
 *
 * <p>免登录凭一次性 token 读取脱敏后的就诊摘要：
 * <ul>
 *   <li><b>一次性</b>：首次成功读取即原子消费并作废，再次访问返回 HTTP 410（41001）。</li>
 *   <li><b>短期有效</b>：签发后 24 小时过期。</li>
 *   <li><b>忽略患者 JWT</b>：不读取登录态，只校验路径中的一次性分享令牌。</li>
 *   <li><b>脱敏只读</b>：字段缺失返回空串或空数组，绝不返回 {@code null}；绝不记录原始 token。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/doctor")
public class DoctorBriefController {

    private final DoctorBriefService doctorBriefService;
    private final boolean trustProxy;

    public DoctorBriefController(
            DoctorBriefService doctorBriefService,
            @Value("${zhidao.chat.limit.trust-proxy:false}") boolean trustProxy) {
        this.doctorBriefService = doctorBriefService;
        this.trustProxy = trustProxy;
    }

    /**
     * 医生凭患者分享的一次性 token 读取就诊摘要。
     *
     * @param token 患者端签发的一次性分享凭证
     * @return 200 + {@link DoctorBriefView}；无效返回 404（40401）；已查阅或过期返回 410（41001）
     */
    @GetMapping("/brief/{token}")
    public ApiResult<DoctorBriefView> brief(@PathVariable String token, HttpServletRequest request) {
        String ip = ClientIp.of(request, trustProxy);
        return ApiResult.ok(doctorBriefService.consumeAndGetBrief(token, ip));
    }
}
