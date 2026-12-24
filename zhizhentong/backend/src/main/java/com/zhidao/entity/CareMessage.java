package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/** 医患消息：医生与患者之间的单向记录（按时间正序组成对话）。 */
@Data
@TableName("care_message")
public class CareMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long senderUserId;

    private Long receiverUserId;

    private String content;

    private LocalDateTime readAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableLogic
    private Integer deleted;
}
