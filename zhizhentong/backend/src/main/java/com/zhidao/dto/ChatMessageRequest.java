package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 发送院内聊天室消息的请求体。
 *
 * <p><b>职责</b>：只接收院区编码与消息正文。发送人身份（id / 姓名 / 角色）
 * 一律由 Service 根据当前登录用户生成，请求体不接受也不会读取这些字段。
 * 发送接口要求登录，校验失败返回 400 / 40001。
 */
public record ChatMessageRequest(

        /** 目标院区编码，必填，最长 32 位；Service 校验该院区存在，否则 40400 */
        @NotBlank(message = "院区编码不能为空")
        @Size(max = 32, message = "院区编码最长 32 位")
        String hospitalCode,

        /** 消息正文，必填，最长 1000 字；Service 会 trim，空白内容拒绝 */
        @NotBlank(message = "消息内容不能为空")
        @Size(max = 1000, message = "消息内容最长 1000 字")
        String content
) {
}
