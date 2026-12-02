package com.zjsru.sy3.domain;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 预约展示视图对象（用于「我的预约」与「医生工作台」）。
 */
@Data
public class AppointmentVO {
    private Long id;
    private String appointmentNo;
    private Long patientUserId;
    private String patientName;
    private Integer doctorId;
    private String doctorName;
    private String doctorTitle;
    private String deptName;
    private String deptLocation;
    private LocalDate visitDate;
    private String slot;
    private String status;
    private LocalDateTime createdAt;
}
