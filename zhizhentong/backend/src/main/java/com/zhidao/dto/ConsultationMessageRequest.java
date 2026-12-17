package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 在线咨询发送消息请求体（患者与医生/管理员共用）。
 *
 * <p>由 Controller 使用 {@code @Valid} 校验；Service 仍会 trim 后检查非空，
 * 会话已关闭时抛 40900。
 */
public record ConsultationMessageRequest(
        /** 消息内容，必填，最长 2000 字符；保存前去除首尾空白 */
        @NotBlank(message = "消息内容不能为空")
        @Size(max = 2000, message = "消息内容不能超过 2000 个字符")
        String content
) {
}
