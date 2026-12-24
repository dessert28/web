package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 患者日常自测指标（不来自医院化验单）。 */
@Data
@TableName("self_metric")
public class SelfMetric {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long memberId;

    /** BP / GLUCOSE / WEIGHT / TEMP */
    private String metricType;

    private Double value1;

    /** BP 时为舒张压 */
    private Double value2;

    private String unit;

    private LocalDate measuredAt;

    private String note;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableLogic
    private Integer deleted;
}
