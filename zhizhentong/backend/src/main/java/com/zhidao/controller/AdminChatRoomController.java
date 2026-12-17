package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.service.PublicServiceService;
import com.zhidao.vo.ChatMessageView;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 管理端 · 院内聊天室消息接口。
 *
 * <p><b>权限边界</b>：位于 {@code /api/admin/chat-messages} 下，由
 * {@code SecurityConfig} 的 {@code /api/admin/** -> hasRole("ADMIN")}
 * 统一拦截：未登录 401、非管理员 403。
 *
 * <p>只提供查看分页与逻辑删除：聊天记录涉及合规追溯，删除仅置
 * {@code deleted=1}，不物理清除行。
 */
@RestController
@RequestMapping("/api/admin/chat-messages")
@RequiredArgsConstructor
public class AdminChatRoomController {

    /** 聊天室消息业务服务（含管理端分页与删除） */
    private final PublicServiceService service;

    /**
     * 管理端聊天室消息分页列表。
     *
     * <p>需要 ADMIN。支持按院区精确筛选与关键词筛选（匹配消息内容或
     * 发送人姓名）；page 从 1 开始，size 默认 20 并由 Service 夹到 1..100；
     * 结果按 id 倒序，最新消息在前。
     *
     * @param hospitalCode 院区编码，可空
     * @param keyword      消息内容 / 发送人关键词，可空
     * @param page         页码，默认 1
     * @param size         每页条数，默认 20
     * @return 分页结果
     */
    @GetMapping
    public ApiResult<PageResult<ChatMessageView>> page(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(service.pageChatMessages(hospitalCode, keyword, page, size));
    }

    /**
     * 删除一条聊天室消息（逻辑删除）。
     *
     * <p>需要 ADMIN。消息不存在返回 40401（404）；删除后患者端聊天室与
     * 管理端列表都不再返回该消息。
     *
     * @param id 消息 id
     * @return 空成功响应
     */
    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        service.deleteChatMessage(id);
        return ApiResult.ok();
    }
}
