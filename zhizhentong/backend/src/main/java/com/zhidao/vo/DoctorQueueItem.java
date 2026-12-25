package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 医生「今日门诊」队列项。
 *
 * <p>只给医生/管理员，按就诊时间排序；患者姓名空时由前端显示“患者 #id”，
 * 不在后端编造姓名。状态直接用英文枚举，由前端翻译。
 */
public record DoctorQueueItem(
        Long bookingId,
        Long userId,
        String patientName,
        String hospitalCode,
        String department,
        LocalDateTime visitTime,
        String status,
        LocalDateTime checkinAt
) {
}
