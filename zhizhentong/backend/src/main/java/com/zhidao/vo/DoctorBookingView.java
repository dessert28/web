package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 医生端查看患者完整预约列表时的预约视图。
 *
 * <p>包含预约状态、院区、科室、医生与签到信息，医生可据此在患者详情中
 * 查看全部预约并推动状态流转（确认 / 完成 / 取消）。
 */
public record DoctorBookingView(
        /** 预约单 id */
        Long id,
        /** 院区编码 */
        String hospitalCode,
        /** 科室名称 */
        String department,
        /** 就诊时间 */
        LocalDateTime visitTime,
        /** 预约状态：CREATED / CONFIRMED / COMPLETED / CANCELLED */
        String status,
        /** 指定医生 id，可为空（按科室挂号） */
        Long doctorId,
        /** 指定医生姓名快照，可为空 */
        String doctorName,
        /** 备注 */
        String remark,
        /** 院方单号，可为空 */
        String externalOrderNo,
        /** 本地签到时间，可为空 */
        LocalDateTime checkinAt,
        /** 创建时间 */
        LocalDateTime createdAt
) {
}
