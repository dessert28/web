package com.zhidao.vo;

import java.time.LocalDateTime;

/** 在线咨询单条消息视图，用于会话详情与发送消息接口的响应。 */
public record MessageView(
        /** 消息主键 consultation_message.id */
        Long id,

        /** 发送者 sys_user.id */
        Long senderId,

        /** 发送时角色快照：PATIENT / DOCTOR / ADMIN */
        String senderRole,

        /** 发送者展示名；查不到 sys_user 时按角色回退为“患者/医生/管理员” */
        String senderName,

        /** 消息正文 */
        String content,

        /** 发送时间 */
        LocalDateTime createdAt
) {
}
