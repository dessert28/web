package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 医生端一次性看诊摘要分享令牌。
 *
 * <p>库中只存 token 的 SHA-256 十六进制摘要（{@code tokenHash}），不存明文；
 * 首次成功调阅即通过原子更新写入 {@code usedAt} 与 {@code viewerIp}，后续请求返回 410。
 */
@Data
@TableName("doctor_brief_token")
public class DoctorBriefToken {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 摘要所属家庭成员 id（NULL=本人） */
    private Long memberId;

    /** 关联预约单 id（可选） */
    private Long bookingId;

    /** 签发时的客户端 IP */
    private String issuedIp;

    private String tokenHash;

    private LocalDateTime expiresAt;

    private LocalDateTime usedAt;

    /** 0 未撤销 / 1 已撤销 */
    private Integer revoked;

    /** 撤销时间（撤销时写入，用于患者端分享记录展示） */
    private LocalDateTime revokedAt;

    private String viewerIp;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableLogic
    private Integer deleted;
}
