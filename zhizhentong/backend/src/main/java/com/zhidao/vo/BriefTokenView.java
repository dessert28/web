package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 患者端签发一次性分享令牌的响应视图。
 */
public record BriefTokenView(
        Long id,
        String token,
        LocalDateTime expiresAt,
        String sharePath
) {
}
