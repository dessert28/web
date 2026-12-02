package com.zjsru.sy3.domain;

import lombok.Data;

import java.time.LocalDate;

/**
 * 医生排班与号源实体，对应 sy3_schedule 表。
 */
@Data
public class Schedule {
    private Long id;
    private Integer doctorId;
    private LocalDate visitDate;
    private String slot;
    private Integer total;
    private Integer remaining;
}
