package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 医生给患者发消息。 */
public record CareMessageRequest(
        @NotBlank(message = "消息内容不能为空") @Size(max = 2000) String content
) {
}
