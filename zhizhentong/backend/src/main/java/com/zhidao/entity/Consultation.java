package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 在线咨询会话。
 *
 * <p>一条会话对应一名患者与一名医生资料。{@code userId} 是发起咨询的患者
 * （sys_user.id），{@code doctorId} 指向医生资料表 doctor.id —— 两者不是
 * 同一张表，不能混用。
 *
 * <p>业务边界：会话仅有 {@code OPEN} / {@code CLOSED} 两种状态；关闭后双方
 * 都不能继续发送消息。患者只能访问自己的会话，医生/管理员在演示口径下可
 * 查看全部会话。归属校验与状态校验统一在 Service 层完成。
 */
@Data
@TableName("consultation")
public class Consultation {

    /** 状态：进行中，可继续收发消息 */
    public static final String STATUS_OPEN = "OPEN";

    /** 状态：已关闭，双方均不可再发消息 */
    public static final String STATUS_CLOSED = "CLOSED";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 患者 sys_user.id（不是医生资料 id） */
    private Long userId;

    /** 医生 doctor.id（不是 sys_user.id） */
    private Long doctorId;

    /** 咨询标题，患者创建时必填，最长 200 字符 */
    private String title;

    /** 患者描述的症状摘要，可为空，最长 1000 字符 */
    private String symptom;

    /** 会话状态：OPEN / CLOSED */
    private String status;

    /** 创建时间，插入时由 MetaTimeHandler 自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 最后更新时间，新消息或关闭会话时刷新，用于列表排序 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记；MyBatis-Plus 自动过滤 deleted=1 的记录 */
    @TableLogic
    private Integer deleted;
}
