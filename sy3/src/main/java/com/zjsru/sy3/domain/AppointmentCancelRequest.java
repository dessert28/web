package com.zjsru.sy3.domain;

import lombok.Data;

/**
 * 取消预约请求 DTO。
 */
@Data
public class AppointmentCancelRequest {
    private Long appointmentId;
}
