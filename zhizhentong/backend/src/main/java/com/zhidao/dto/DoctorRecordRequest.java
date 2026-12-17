package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 医生端为患者补录就诊记录的请求体。
 *
 * <p>写入的 {@code userId} 来自路径参数并由 Service 校验必须是 PATIENT，
 * 落库 source 固定为 {@code DOCTOR}。{@code ocrText} 同样只应填写脱敏后的
 * 文本，原始影像/照片不得进入服务端。
 */
public record DoctorRecordRequest(
        /** 就诊日期，必填，格式 yyyy-MM-dd */
        @NotNull(message = "就诊日期不能为空")
        LocalDate visitDate,

        /** 院区编码，必填，对应 hospital.hospital_code（跨院标识，非外键） */
        @NotBlank(message = "院区编码不能为空")
        String hospitalCode,

        /** 科室名称，可选，保存时空白转为 null */
        String department,

        /** 脱敏后的诊断摘要，必填，最长 500 字符 */
        @NotBlank(message = "诊断摘要不能为空")
        @Size(max = 500, message = "诊断摘要不能超过 500 个字符")
        String diagnosisBrief,

        /** 脱敏后的病历原文/备注，可选，最长 10000 字符；禁止存放未脱敏原文 */
        @Size(max = 10000, message = "病历原文/备注不能超过 10000 个字符")
        String ocrText
) {
}
