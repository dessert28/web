package com.zhidao.vo;

import java.time.LocalDateTime;

/** 患者端一次性摘要分享记录列表项（不含原始 token，库中只存哈希）。 */
public record BriefShareItem(
        Long id,
        Long bookingId,
        LocalDateTime expiresAt,
        LocalDateTime usedAt,
        LocalDateTime revokedAt,
        LocalDateTime createdAt,
        String status
) {
}
