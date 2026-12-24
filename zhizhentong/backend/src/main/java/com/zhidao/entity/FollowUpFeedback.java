package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 患者对随访计划的结构化反馈。 */
@Data
@TableName("follow_up_feedback")
public class FollowUpFeedback {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long planId;

    private Long patientUserId;

    private Long doctorUserId;

    private Long memberId;

    /** BETTER / SAME / WORSE */
    private String symptomChange;

    private String symptomNote;

    /** REGULAR / OCCASIONAL_MISSED / NOT_TAKING / NO_MEDICATION */
    private String medicationAdherence;

    private String medicationNote;

    private Boolean rechecked;

    private LocalDate recheckedDate;

    /** 提交时最近自测指标快照 */
    private String metricSnapshot;

    private String note;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableLogic
    private Integer deleted;
}
