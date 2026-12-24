package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 患者回复医生消息。 */
public record PatientReplyRequest(
        @NotNull(message = "接收医生不能为空") Long receiverId,
        @NotBlank(message = "消息内容不能为空") @Size(max = 2000) String content
) {
}
