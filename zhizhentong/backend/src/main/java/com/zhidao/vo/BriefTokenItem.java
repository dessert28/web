package com.zhidao.vo;

import java.time.LocalDateTime;

/** 患者端有效一次性分享令牌列表项（不含原始 token，库中只存哈希）。 */
public record BriefTokenItem(
        Long id,
        Long bookingId,
        LocalDateTime expiresAt,
        LocalDateTime createdAt
) {
}
