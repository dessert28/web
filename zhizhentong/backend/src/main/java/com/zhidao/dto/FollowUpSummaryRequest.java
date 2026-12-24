package com.zhidao.dto;

import java.util.List;

/** 随访摘要请求：只收随访反馈字段，最多取前 20 条，不落库。 */
public record FollowUpSummaryRequest(List<FeedbackItem> feedbacks) {

    public record FeedbackItem(
            String symptomChange,
            String symptomNote,
            String medicationAdherence,
            String medicationNote,
            Boolean rechecked,
            String recheckedDate,
            String metricSnapshot,
            String note,
            String createdAt
    ) {
    }
}
