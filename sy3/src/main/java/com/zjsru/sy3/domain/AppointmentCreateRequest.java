package com.zjsru.sy3.domain;

import lombok.Data;

/**
 * 提交预约请求 DTO。
 */
@Data
public class AppointmentCreateRequest {
    private Integer doctorId;
    private String visitDate;
    private String slot;
}
