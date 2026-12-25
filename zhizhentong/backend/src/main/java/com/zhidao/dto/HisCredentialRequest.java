package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 院方 HIS 凭据创建请求。appKey/appSecret 留空时由服务端生成。
 */
public record HisCredentialRequest(
        @NotBlank(message = "院区编码不能为空") String hospitalCode,
        @Size(max = 64) String label,
        @Size(max = 128) String contact,
        @Size(max = 64) String appKey,
        @Size(max = 128) String appSecret
) {
}
