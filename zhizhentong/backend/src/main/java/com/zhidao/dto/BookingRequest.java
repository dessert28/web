package com.zhidao.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/**
 * 建预约单请求。
 *
 * <p>仅由已登录用户调用 {@code POST /api/bookings} 传入，
 * 患者身份（userId）由 Controller 从 JWT 读取，不在此 DTO 中接收。
 *
 * <p>{@code @Future} 拦掉"约到昨天"这种输入。它看着多余，
 * 但排程 Agent 拼错一个年份（2025 → 2024）就会造出一张永远不会到期的单子，
 * 而提醒引擎会为它排一条永远不触发的提醒 —— 这种静默错误最难查。
 *
 * <p>{@code doctorId} 可选：传了就按指定医生的排班号源下单，
 * 不传则保持原有"按科室挂号"链路完全不变。
 */
public record BookingRequest(
        /** 院区编码，必填；Service 会通过适配器校验院区已接入 */
        @NotBlank(message = "院区编码不能为空") String hospitalCode,

        /** 科室名称，必填；指定医生时还必须与医生所属科室名一致 */
        @NotBlank(message = "科室不能为空") String department,

        /** 就诊时间，必填且必须是将来时间；小时决定医生排班的 AM/PM 时段 */
        @NotNull(message = "就诊时间不能为空") @Future(message = "就诊时间必须在将来") LocalDateTime visitTime,

        /** 患者备注，选填，最长 500 位（与数据库列长度一致） */
        String remark,

        /** 指定医生 id，选填；非空时校验医生启用、院区/科室归属及排班号源 */
        Long doctorId
) {
    /**
     * 兼容原有按科室挂号的四参调用。
     *
     * @param hospitalCode 院区编码
     * @param department   科室名称
     * @param visitTime    就诊时间
     * @param remark       患者备注
     */
    public BookingRequest(String hospitalCode, String department, LocalDateTime visitTime, String remark) {
        this(hospitalCode, department, visitTime, remark, null);
    }
}
