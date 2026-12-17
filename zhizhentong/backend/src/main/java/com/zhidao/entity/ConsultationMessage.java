package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 在线咨询消息。
 *
 * <p>每条消息归属一条 {@link Consultation} 会话。{@code senderId} 是发送者的
 * sys_user.id；{@code senderRole} 记录发送时的角色（PATIENT / DOCTOR / ADMIN），
 * 用于展示与审计，避免账号角色变更后历史消息错位。
 *
 * <p>写入边界：患者只能向自己且状态为 OPEN 的会话发送；医生/管理员回复时
 * 由 Service 校验会话存在且为 OPEN，并依据 sys_user.role 写入 senderRole。
 */
@Data
@TableName("consultation_message")
public class ConsultationMessage {

    /** 发送者角色：患者 */
    public static final String ROLE_PATIENT = "PATIENT";

    /** 发送者角色：医生 */
    public static final String ROLE_DOCTOR = "DOCTOR";

    /** 发送者角色：管理员（管理员按医生端口径回复时使用） */
    public static final String ROLE_ADMIN = "ADMIN";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属咨询会话 consultation.id */
    private Long consultationId;

    /** 发送者 sys_user.id（患者、医生、管理员都统一指向 sys_user） */
    private Long senderId;

    /** 发送时角色快照：PATIENT / DOCTOR / ADMIN */
    private String senderRole;

    /** 消息正文，去除首尾空白后最长 2000 字符 */
    private String content;

    /** 发送时间，插入时由 MetaTimeHandler 自动填充；消息按 id 升序展示 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 逻辑删除标记；MyBatis-Plus 自动过滤 deleted=1 的记录 */
    @TableLogic
    private Integer deleted;
}
