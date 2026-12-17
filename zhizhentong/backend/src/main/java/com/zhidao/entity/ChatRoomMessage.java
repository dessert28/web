package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 院内聊天室消息。
 *
 * <p><b>职责</b>：持久化患者 / 院方在某个院区聊天室里的公开留言，对应
 * {@code chat_room_message} 表。
 *
 * <p><b>业务边界</b>：发送人 id 来自登录身份；发送人姓名与角色在发送时
 * 快照到消息行 —— 历史消息展示的是当时是谁说的，不随用户之后改名或
 * 改角色而变化。读取与发送均要求登录；管理端删除走逻辑删除以便追溯。
 */
@Data
@TableName("chat_room_message")
public class ChatRoomMessage {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属院区编码，非空；发送前由 Service 校验院区存在 */
    private String hospitalCode;

    /** 发送人用户 id，来自当前登录身份 */
    private Long senderId;

    /** 发送人展示名快照：优先 displayName，为空时回退 username */
    private String senderName;

    /** 发送人角色快照：如 PATIENT / DOCTOR / ADMIN */
    private String senderRole;

    /** 消息正文，非空，最长 1000 字（入库前 trim） */
    private String content;

    /** 创建时间，由 MyBatis-Plus 自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 逻辑删除标记：0 未删除 / 1 已删除 */
    @TableLogic
    private Integer deleted;
}
