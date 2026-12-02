package com.zjsru.sy3.domain;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 患者预约挂号记录实体，对应 sy3_appointment 表。
 */
@Data
public class Appointment {
    private Long id;
    private String appointmentNo;
    private Long patientUserId;
    private Integer doctorId;
    private Long scheduleId;
    private LocalDate visitDate;
    private String slot;
    private String status;
    private LocalDateTime createdAt;
}
