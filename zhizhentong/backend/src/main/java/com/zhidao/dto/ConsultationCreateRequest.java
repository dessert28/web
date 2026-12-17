package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 患者发起在线咨询的请求体。
 *
 * <p>由 Controller 使用 {@code @Valid} 触发校验，Service 还会二次校验
 * doctorId 对应医生存在且启用（否则抛 40400）。
 */
public record ConsultationCreateRequest(
        /** 目标医生 doctor.id，必填；医生不存在或已停用返回 40400 */
        @NotNull(message = "请选择医生")
        Long doctorId,

        /** 咨询标题，必填，最长 200 字符；保存时去除首尾空白 */
        @NotBlank(message = "咨询标题不能为空")
        @Size(max = 200, message = "咨询标题不能超过 200 个字符")
        String title,

        /** 症状描述，可选，最长 1000 字符；有值时作为会话首条患者消息写入 */
        @Size(max = 1000, message = "症状描述不能超过 1000 个字符")
        String symptom
) {
}
