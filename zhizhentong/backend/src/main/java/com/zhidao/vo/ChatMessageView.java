package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 院内聊天室消息视图。
 *
 * <p>患者端聊天室与管理端消息列表共用；发送人姓名与角色是发送时的快照。
 */
public record ChatMessageView(
        /** 消息 id */
        Long id,
        /** 所属院区编码 */
        String hospitalCode,
        /** 发送人用户 id */
        Long senderId,
        /** 发送人展示名快照 */
        String senderName,
        /** 发送人角色快照（PATIENT / DOCTOR / ADMIN） */
        String senderRole,
        /** 消息正文 */
        String content,
        /** 创建时间 */
        LocalDateTime createdAt
) {
}
