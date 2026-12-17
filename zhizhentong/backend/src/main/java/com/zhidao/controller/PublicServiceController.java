package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.ChatMessageRequest;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.PublicServiceService;
import com.zhidao.vo.ChatMessageView;
import com.zhidao.vo.SharedResourceView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 患者端 · 院内公共服务接口。
 *
 * <p><b>权限边界</b>
 * <ul>
 *   <li>{@code GET /api/services/resources} 为公开只读接口（SecurityConfig
 *       显式 permitAll），未登录也可浏览院方公共资源；</li>
 *   <li>{@code GET/POST /api/services/chat-messages} 走默认 authenticated，
 *       必须携带有效 JWT；发送人身份只能来自 {@link CurrentUser#id()}。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/services")
@RequiredArgsConstructor
public class PublicServiceController {

    /** 公共资源与聊天室业务服务 */
    private final PublicServiceService service;

    /**
     * 查询当前启用中的院内公共资源（公开接口，无需登录）。
     *
     * <p>仅返回 {@code enabled=true} 的资源；支持按院区、资源类型、关键词
     * 过滤，结果按院区编码、id 升序。参数全部可选，空串/空白视为不筛选。
     *
     * @param hospitalCode 院区编码，可空
     * @param resourceType 资源类型，可空
     * @param keyword      标题 / 简介关键词，可空
     * @return 启用中的资源列表
     */
    @GetMapping("/resources")
    public ApiResult<List<SharedResourceView>> resources(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String keyword) {
        return ApiResult.ok(service.listResources(hospitalCode, resourceType, keyword));
    }

    /**
     * 查询某院区最近的院内聊天室消息。
     *
     * <p>需要登录。{@code hospitalCode} 必填但由 Service 校验（空白抛 40001
     * → 400）；{@code limit} 默认 50，最终夹到 1..100；返回按 id 升序，
     * 便于前端直接按聊天时间线渲染。
     *
     * @param hospitalCode 院区编码，必填（缺失或空白返回 400）
     * @param limit        最多返回条数，默认 50
     * @return 该院区最近消息列表（旧在前、新在后）
     */
    @GetMapping("/chat-messages")
    public ApiResult<List<ChatMessageView>> chatMessages(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(defaultValue = "50") int limit) {
        return ApiResult.ok(service.listChatMessages(hospitalCode, limit));
    }

    /**
     * 以当前登录用户身份发送一条院内聊天室消息。
     *
     * <p>需要登录；请求体经 {@code @Valid} 校验（院区编码与正文非空、
     * 正文最长 1000 字，失败返回 400 / 40001）。院区不存在返回 40400；
     * 发送人 id / 姓名 / 角色均由服务端根据当前用户生成，不接受请求体指定。
     *
     * @param req 消息请求体（院区编码 + 正文）
     * @return 新建消息视图（含 id、发送人快照与创建时间）
     */
    @PostMapping("/chat-messages")
    public ApiResult<ChatMessageView> postChatMessage(@Valid @RequestBody ChatMessageRequest req) {
        return ApiResult.ok(service.postChatMessage(CurrentUser.id(), req.hospitalCode(), req.content()));
    }
}
