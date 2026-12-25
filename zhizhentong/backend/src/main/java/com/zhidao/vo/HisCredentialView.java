package com.zhidao.vo;

import java.time.LocalDateTime;

/** 院方凭据视图：绝不包含 appSecret。 */
public record HisCredentialView(
        Long id,
        String hospitalCode,
        String appKey,
        String label,
        String contact,
        Boolean enabled,
        LocalDateTime lastUsedAt,
        LocalDateTime createdAt
) {
}
