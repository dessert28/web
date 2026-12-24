package com.zhidao.service;

import com.zhidao.agent.ChatClientFactory;
import com.zhidao.agent.LlmConfigService;
import com.zhidao.agent.ReviewerAgent;
import com.zhidao.dto.FollowUpSummaryRequest;
import com.zhidao.dto.FollowUpSummaryRequest.FeedbackItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 随访反馈摘要 —— 移植 zhidao frontend/server/agents/followup-summary.ts。
 *
 * <p>规则优先：
 * <ol>
 *   <li>没有 LLM / 调用失败 / 输出被安全规则拦截 → 本地规则拼接摘要；</li>
 *   <li>有 LLM → 严格只做归纳（不诊断、不调整用药），输出再过 Reviewer 的安全规则表，
 *       拦截则回退规则摘要。</li>
 * </ol>
 *
 * <p>输入只包含随访反馈字段，不包含病历原文或身份信息。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CareSummaryService {

    public static final String DISCLAIMER =
            "以上为患者自填随访反馈的结构化摘要，不构成诊断或用药建议；请医生结合病历与面诊判断。";

    private static final int MAX_INPUT_FEEDBACKS = 20;
    private static final Map<String, String> SYMPTOM_LABEL = Map.of(
            "BETTER", "症状较前好转",
            "SAME", "症状无明显变化",
            "WORSE", "症状较前加重");
    private static final Map<String, String> ADHERENCE_LABEL = Map.of(
            "REGULAR", "按医嘱规律服药",
            "OCCASIONAL_MISSED", "偶尔漏服",
            "NOT_TAKING", "未服药",
            "NO_MEDICATION", "目前未用药");

    private static final String SYSTEM_PROMPT = String.join("\n",
            "你是医生工作台的随访信息整理助手。",
            "只根据给出的随访反馈做客观归纳，不得诊断疾病、不得给用药/剂量/停药建议、不得推测未提供的信息。",
            "用中文输出不超过 180 字的一段摘要，按症状变化、用药情况、是否复查、自测指标组织；如有症状加重，提示医生重点查看。");

    private final LlmConfigService config;
    private final ChatClientFactory clientFactory;
    private final ReviewerAgent reviewerAgent;

    public record FollowUpSummaryResult(String summary, String source, Boolean degraded, String disclaimer) {
    }

    public FollowUpSummaryResult summarize(FollowUpSummaryRequest request) {
        List<FeedbackItem> feedbacks = request == null || request.feedbacks() == null
                ? List.of()
                : request.feedbacks().stream().filter(f -> f != null).limit(MAX_INPUT_FEEDBACKS).toList();
        String rule = buildRuleSummary(feedbacks);
        if (feedbacks.isEmpty()) {
            return new FollowUpSummaryResult(rule, "rule", null, DISCLAIMER);
        }

        if (!config.isConfigured()) {
            return new FollowUpSummaryResult(rule, "rule", true, DISCLAIMER);
        }
        Optional<ChatClient> client = clientFactory.create();
        if (client.isEmpty()) {
            return new FollowUpSummaryResult(rule, "rule", true, DISCLAIMER);
        }

        StringBuilder prompt = new StringBuilder("[");
        for (int i = 0; i < Math.min(5, feedbacks.size()); i++) {
            FeedbackItem f = feedbacks.get(i);
            if (i > 0) prompt.append(',');
            prompt.append('{')
                    .append("\"symptomChange\":\"").append(escape(cleanText(f.symptomChange(), 20))).append("\",")
                    .append("\"symptomNote\":\"").append(escape(cleanText(f.symptomNote(), 200))).append("\",")
                    .append("\"medicationAdherence\":\"").append(escape(cleanText(f.medicationAdherence(), 30))).append("\",")
                    .append("\"medicationNote\":\"").append(escape(cleanText(f.medicationNote(), 200))).append("\",")
                    .append("\"rechecked\":").append(Boolean.TRUE.equals(f.rechecked())).append(',')
                    .append("\"recheckedDate\":\"").append(escape(cleanText(f.recheckedDate(), 20))).append("\",")
                    .append("\"metricSnapshot\":\"").append(escape(cleanText(f.metricSnapshot(), 300))).append("\",")
                    .append("\"note\":\"").append(escape(cleanText(f.note(), 200))).append("\",")
                    .append("\"createdAt\":\"").append(escape(cleanText(f.createdAt(), 30))).append("\"")
                    .append('}');
        }
        prompt.append(']');

        try {
            String llmText = client.get().prompt()
                    .system(SYSTEM_PROMPT)
                    .user(prompt.toString())
                    .call()
                    .content();
            if (llmText == null || llmText.isBlank()) {
                return new FollowUpSummaryResult(rule, "rule", true, DISCLAIMER);
            }
            ReviewerAgent.SafetyResult safe = reviewerAgent.applySafetyRules(llmText);
            if (safe.blocked() || safe.answer() == null || safe.answer().trim().isEmpty()) {
                return new FollowUpSummaryResult(rule, "rule", true, DISCLAIMER);
            }
            return new FollowUpSummaryResult(safe.answer().trim(), "llm", null, DISCLAIMER);
        } catch (Exception e) {
            // 不把反馈正文写进日志
            log.warn("[随访摘要] 模型调用失败，回退规则摘要: {}", e.getClass().getSimpleName());
            return new FollowUpSummaryResult(rule, "rule", true, DISCLAIMER);
        }
    }

    /** 规则摘要（对照 buildRuleSummary）：最多最近 3 条，WORSE 追加重点查看提示。 */
    public static String buildRuleSummary(List<FeedbackItem> feedbacks) {
        if (feedbacks == null || feedbacks.isEmpty()) {
            return "暂无随访反馈。";
        }
        List<FeedbackItem> recent = feedbacks.stream().filter(f -> f != null).limit(3).toList();
        if (recent.isEmpty()) return "暂无随访反馈。";
        StringBuilder sb = new StringBuilder();
        sb.append("最近 ").append(recent.size()).append(" 条随访反馈：");
        for (int i = 0; i < recent.size(); i++) {
            FeedbackItem f = recent.get(i);
            String date = cleanText(f.createdAt(), 16).replace('T', ' ');
            sb.append('\n').append(i + 1).append(". ");
            if (!date.isEmpty()) sb.append(date).append('：');
            sb.append(describeOne(f));
        }
        boolean worst = recent.stream()
                .anyMatch(f -> "WORSE".equalsIgnoreCase(f.symptomChange() == null ? "" : f.symptomChange()));
        if (worst) {
            sb.append("\n提示：有反馈记录症状较前加重，请医生重点查看。");
        }
        return sb.toString();
    }

    private static String describeOne(FeedbackItem f) {
        StringBuilder sb = new StringBuilder();
        String change = SYMPTOM_LABEL.getOrDefault(
                f.symptomChange() == null ? "" : f.symptomChange().toUpperCase(), "症状变化未填");
        sb.append(change);
        String symNote = cleanText(f.symptomNote(), 200);
        if (!symNote.isEmpty()) sb.append("；症状补充：").append(symNote);

        String adherence = "";
        if (f.medicationAdherence() != null && !f.medicationAdherence().isBlank()) {
            String raw = f.medicationAdherence().trim();
            adherence = ADHERENCE_LABEL.getOrDefault(raw.toUpperCase(), raw);
        }
        if (!adherence.isEmpty()) sb.append("；用药：").append(adherence);
        String medNote = cleanText(f.medicationNote(), 200);
        if (!medNote.isEmpty()) sb.append("；用药补充：").append(medNote);

        if (Boolean.TRUE.equals(f.rechecked())) {
            String date = cleanText(f.recheckedDate(), 20);
            sb.append(date.isEmpty() ? "；已复查" : "；已复查（" + date + "）");
        } else {
            sb.append("；尚未复查");
        }
        String metric = cleanText(f.metricSnapshot(), 300);
        if (!metric.isEmpty()) sb.append("；最近自测：").append(metric);
        String note = cleanText(f.note(), 200);
        if (!note.isEmpty()) sb.append("；其他：").append(note);
        return sb.toString();
    }

    private static String cleanText(String v, int max) {
        if (v == null) return "";
        String s = v.trim();
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
