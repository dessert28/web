package com.zhidao.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/** 患者改约请求：换就诊时间，可选换同院区同科室的医生。 */
public record RescheduleRequest(
        @NotNull(message = "新的就诊时间不能为空")
        @Future(message = "新的就诊时间必须在将来")
        LocalDateTime visitTime,

        Long doctorId
) {
}
