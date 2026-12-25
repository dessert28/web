package com.zhidao.dto;

import jakarta.validation.constraints.Size;

/** 院方 HIS 凭据局部更新；null 表示不改。 */
public record HisCredentialUpdateRequest(
        Boolean enabled,
        @Size(max = 64) String label,
        @Size(max = 128) String contact
) {
}
