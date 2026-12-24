package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 患者用药计划：由患者自己填写，提醒引擎据此生成每日服药提醒。 */
@Data
@TableName("medication_plan")
public class MedicationPlan {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** NULL=本人；非空=家庭成员 id */
    private Long memberId;

    private String drugName;

    private String dose;

    /** 逗号分隔的 HH:mm，如 08:00,20:00 */
    private String times;

    private LocalDate startDate;

    private LocalDate endDate;

    private Boolean enabled;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
