package com.zhidao.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 知识库文档视图。
 *
 * <p>列表接口只填充 {@code summary} 并将 {@code content} 置空，
 * 避免一次分页拉回全部正文；详情与保存接口返回完整 {@code content}。
 */
public record KnowledgeDocView(
        Long id,
        String title,
        String docType,
        String hospitalCode,
        String department,
        String summary,
        String content,
        String status,
        LocalDate effectiveFrom,
        LocalDate expireAt,
        Integer chunkCount,
        LocalDateTime indexedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
