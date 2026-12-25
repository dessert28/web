package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/** 院方队列/叫号最近快照（按院区 + 院方单号唯一）。 */
@Data
@TableName("booking_queue_state")
public class BookingQueueState {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String externalOrderNo;

    private String hospitalCode;

    private String department;

    private String queueNo;

    private String pickupCode;

    /** WAITING / CALLED / IN_CONSULT / DONE / MISSED / CANCELLED */
    private String state;

    private String currentCalledNo;

    private Integer aheadCount;

    private Integer waitMinutes;

    private String room;

    /** HIS / LOCAL */
    private String source;

    /** 院方数据生成时间（用于判断快照是否过期） */
    private LocalDateTime reportedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
