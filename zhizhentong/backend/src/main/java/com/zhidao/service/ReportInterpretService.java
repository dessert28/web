package com.zhidao.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.ChatClientFactory;
import com.zhidao.agent.LlmConfigService;
import com.zhidao.agent.TermExplainer;
import com.zhidao.agent.rag.Bm25Search;
import com.zhidao.agent.rag.HybridSearch;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 报告循证解读：解析 + 术语补词（可降级）+ 知识库依据 + 复查提醒草稿（不落库）。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportInterpretService {

    public static final String CAVEAT =
            "术语仅为字面解释，依据来自知识库科普内容，不判断结果轻重；复查提醒只是依据报告文字生成的草稿，"
                    + "不会自动创建，请对照报告原文并遵医嘱确认。以上内容不构成诊断或治疗建议。";

    private static final Pattern FINDINGS_RE = Pattern.compile(
            "(?:检查|影像|X线|超声|内镜|CT|MRI|磁共振)?\\s*(?:所见|表现|描述|特征)\\s*[:：]\\s*([\\s\\S]*?)(?=(?:检查|影像|X线|超声|内镜|CT|MRI|磁共振)?\\s*(?:结论|诊断|提示|意见|印象)\\s*[:：]|$)");
    private static final Pattern CONCLUSION_RE = Pattern.compile(
            "(?:检查|影像|X线|超声|内镜|CT|MRI|磁共振)?\\s*(?:结论|诊断|提示|意见|印象)\\s*[:：]\\s*([\\s\\S]*)$");
    private static final Pattern BODY_PART_RE = Pattern.compile(
            "(胸部|腹部|头颅|颅脑|颈部|颈动脉|心脏|肝胆|胆囊|胰腺|脾脏|双肾|泌尿系|盆腔|乳腺|甲状腺|膝关节|腰椎|颈椎|全身)");
    private static final Pattern NORMAL_PHRASES = Pattern.compile(
            "未见明显异常|未见异常|未见明显病变|未见明显实质性病变|大致正常|在正常范围|未见明显狭窄|阴性|无异常");
    private static final Pattern FOLLOW_UP_WORDS = Pattern.compile(
            "结节|增厚|斑块|糜烂|肿大|积液|狭窄|钙化|占位|息肉|溃疡|囊肿|结石|异常|建议.{0,6}(复查|随访|进一步)|请.{0,4}(复查|随访)");
    private static final Pattern FOLLOW_UP_ADVICE = Pattern.compile(
            "(?:建议|请|需要|需|应|宜|定期|按时|择期)[^。；\\n]{0,16}(?:复查|随访|复诊)"
                    + "|(?:\\d+(?:\\.\\d+)?(?:\\s*[-–—~至到]\\s*\\d+(?:\\.\\d+)?)?\\s*(?:个月|月|周|星期|年)(?:后|左右)?(?:复查|随访|复诊))");
    private static final Pattern INTERVAL = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*(?:[-–—~至到]\\s*(\\d+(?:\\.\\d+)?)\\s*)?(个月|月|周|星期|年)");
    private static final Pattern FOLLOW_UP_VERB = Pattern.compile("复查|随访|复诊");
    private static final Pattern OFFICE_RECORD = Pattern.compile("处方|主诉|现病史|既往史|体格检查|查体|医嘱|用法|用药");

    private static final List<Kinds> KIND_PATTERNS = List.of(
            new Kinds("PATHOLOGY", Pattern.compile("病理(?:诊断|检查|报告)|石蜡|免疫组化|镜下见.*细胞")),
            new Kinds("ENDOSCOPY", Pattern.compile("内镜|胃镜|肠镜|支气管镜|喉镜|贲门|胃窦|十二指肠球部")),
            new Kinds("MRI", Pattern.compile("磁共振|MRI|MR[I]?\\s*(平扫|增强)", Pattern.CASE_INSENSITIVE)),
            new Kinds("CT", Pattern.compile("CT\\s*(平扫|增强|检查|报告)?|螺旋CT|CT值", Pattern.CASE_INSENSITIVE)),
            new Kinds("ULTRASOUND", Pattern.compile("超声|彩超|B超|多普勒|彩色多普勒")),
            new Kinds("XRAY", Pattern.compile("X\\s*线|X光|DR|胸片|摄片|正位片|侧位片|放射科", Pattern.CASE_INSENSITIVE)),
            new Kinds("LAB", Pattern.compile("化验|检验|生化|血常规|尿常规|参考范围|mmol/L|g/L"))
    );

    private record Kinds(String kind, Pattern re) {
    }

    public record ReportSource(String docId, String title, String snippet, double score) {
    }

    public record FollowUpReminderDraft(boolean shouldRemind, String title, String detail,
                                        String reason, String dueHint, String suggestedDate,
                                        boolean draftOnly) {
    }

    public record InterpretResult(boolean ok, Map<String, Object> parsed, List<TermExplainer.AiTerm> terms,
                                  Map<String, String> termsUnavailable, List<ReportSource> sources,
                                  FollowUpReminderDraft reminderDraft, String caveat) {
    }

    private final LlmConfigService config;
    private final ChatClientFactory clientFactory;
    private final TermExplainer explainer;
    private final HybridSearch hybridSearch;
    private final ObjectMapper json;

    public InterpretResult interpret(String text, List<String> knownInput, String fileName, LocalDate now) {
        String src = text == null ? "" : text.trim();
        String kind = detectKind(src, fileName);
        String findings = firstGroup(FINDINGS_RE, src);
        String conclusion = firstGroup(CONCLUSION_RE, src);
        String bodyPart = firstGroup(BODY_PART_RE, src);
        boolean needsFollowUp = needsFollowUp(conclusion);

        List<String> known = knownInput == null ? List.of()
                : knownInput.stream().filter(java.util.Objects::nonNull).map(String::trim)
                .filter(s -> !s.isEmpty()).limit(40).toList();

        List<TermExplainer.AiTerm> terms = new ArrayList<>();
        Map<String, String> unavailable = null;
        if (!config.isConfigured() || clientFactory.create().isEmpty()) {
            unavailable = Map.of("reason", "no_model", "message", "未配置模型，当前只用内置词库");
        } else {
            try {
                String clipped = src.length() > 4000 ? src.substring(0, 4000) : src;
                String prompt = "报告原文：\n" + clipped + "\n\n以下词已经解释过，不要重复："
                        + (known.isEmpty() ? "无" : String.join("、", known))
                        + "\n请列出原文中其余普通人不理解的专业术语及字面含义。"
                        + "\n只返回 JSON：{\"terms\":[{\"term\":\"...\",\"explanation\":\"...\"}]}";
                String answer = clientFactory.create().get().prompt()
                        .system(TermExplainer.SYSTEM_PROMPT).user(prompt).call().content();
                if (answer == null || answer.isBlank()) {
                    unavailable = Map.of("reason", "failed", "message", "模型调用失败，可稍后再试");
                } else {
                    terms = explainer.sanitizeTerms(extractJson(answer), clipped, known);
                }
            } catch (Exception e) {
                log.warn("[report] 解读术语失败: {}", e.getClass().getSimpleName());
                unavailable = Map.of("reason", "failed", "message", "模型调用失败，可稍后再试");
            }
        }

        List<ReportSource> sources = findSources(src, kind, bodyPart, conclusion, findings);
        FollowUpReminderDraft draft = buildDraft(needsFollowUp, conclusion, findings, src, now);

        Map<String, Object> parsed = new LinkedHashMap<>();
        parsed.put("kind", kind);
        parsed.put("bodyPart", bodyPart);
        parsed.put("conclusion", conclusion);
        parsed.put("needsFollowUp", needsFollowUp);
        return new InterpretResult(true, parsed, terms, unavailable, sources, draft, CAVEAT);
    }

    private List<ReportSource> findSources(String text, String kind, String bodyPart,
                                           String conclusion, String findings) {
        String core = conclusion != null ? conclusion : findings != null ? findings : text;
        if (core == null || core.isBlank()) return List.of();
        String query = ((bodyPart == null ? "" : bodyPart + " ") + ("OTHER".equals(kind) ? "" : kind + " ") + core)
                .replaceAll("\\s+", " ").trim();
        if (query.length() > 120) query = query.substring(0, 120);
        try {
            List<Bm25Search.SearchHit> hits = hybridSearch.search(query, 3);
            List<ReportSource> out = new ArrayList<>();
            for (Bm25Search.SearchHit h : hits) {
                if (h.getScore() < 0.2) continue;
                String snippet = h.getDoc().getContent().replaceAll("\\s+", " ").trim();
                if (snippet.length() > 160) snippet = snippet.substring(0, 160);
                out.add(new ReportSource(h.getDoc().getDocId(), h.getDoc().getTitle(), snippet, h.getScore()));
                if (out.size() >= 3) break;
            }
            return out;
        } catch (Exception e) {
            return List.of();
        }
    }

    private FollowUpReminderDraft buildDraft(boolean needsFollowUp, String conclusion,
                                             String findings, String text, LocalDate now) {
        boolean should = needsFollowUp || FOLLOW_UP_ADVICE.matcher(text == null ? "" : text).find();
        if (!should) return null;
        Interval interval = extractInterval(conclusion, findings, text);
        String rawQuote = interval != null ? interval.snippet
                : conclusion != null ? conclusion : findings != null ? findings : text;
        rawQuote = rawQuote == null ? "" : rawQuote.replaceAll("\\s+", " ").trim();
        String quote = rawQuote.length() > 80 ? rawQuote.substring(0, 80) + "…" : rawQuote;
        String suggestedDate = interval == null ? null : suggestDate(now, interval).toString();
        String title = "复查提醒草稿：报告原文「" + clip(quote, 36) + "」";
        String timing = interval != null
                ? "报告中提到的复查时间窗为「" + interval.matchText + "」，建议日期仅按区间下限估算，实际时间请遵医嘱。"
                : "报告中未写明具体复查间隔，请按报告建议时间安排。";
        String detail = "报告原文：「" + quote + "」" + timing
                + "这是依据报告文字生成的草稿，不会自动创建提醒；请对照报告原文并与医生确认。";
        String reason = "报告原文出现需要复查/随访的表述：「" + quote + "」。"
                + "据此生成复查提醒草稿，是否创建以及何时复查请以报告原文与医生意见为准。";
        String dueHint = interval != null
                ? "按报告原文「" + interval.matchText + "」的下限估算为 " + (suggestedDate == null ? "未计算出的日期" : suggestedDate)
                + "；实际请以报告原文与医生意见为准。"
                : "报告未写明具体复查时间，请按报告建议时间并遵医嘱安排。";
        return new FollowUpReminderDraft(true, title, detail, reason, dueHint, suggestedDate, true);
    }

    private record Interval(double lower, String unit, String matchText, String snippet) {
    }

    private Interval extractInterval(String conclusion, String findings, String text) {
        for (String seg : List.of(conclusion == null ? "" : conclusion,
                findings == null ? "" : findings, text == null ? "" : text)) {
            if (seg.isBlank()) continue;
            String normalized = seg.replaceAll("\\s+", " ").trim();
            Matcher m = INTERVAL.matcher(normalized);
            Interval best = null;
            double bestDays = Double.MAX_VALUE;
            while (m.find()) {
                double lower;
                try {
                    lower = Double.parseDouble(m.group(1));
                } catch (NumberFormatException e) {
                    continue;
                }
                if (lower <= 0) continue;
                String unitText = m.group(3) == null ? "个月" : m.group(3);
                String unit = unitText.contains("周") || unitText.contains("星期") ? "week"
                        : unitText.contains("年") ? "year" : "month";
                String nearAfter = normalized.substring(m.end(), Math.min(normalized.length(), m.end() + 16));
                String sentence = sentenceAround(normalized, m.start(), m.end());
                if (!FOLLOW_UP_VERB.matcher(sentence + " " + nearAfter).find()) continue;
                double days = "week".equals(unit) ? lower * 7 : "year".equals(unit) ? lower * 365 : lower * 30;
                if (days < bestDays) {
                    bestDays = days;
                    best = new Interval(lower, unit, m.group().replaceAll("\\s+", " ").trim(), sentence);
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    private static String sentenceAround(String source, int start, int end) {
        int lastBreak = Math.max(Math.max(source.lastIndexOf('。', Math.max(0, start - 1)),
                source.lastIndexOf('；', Math.max(0, start - 1))), source.lastIndexOf(';', Math.max(0, start - 1)));
        int next = -1;
        for (char ch : new char[]{'。', '；', ';'}) {
            int i = source.indexOf(ch, end);
            if (i >= 0 && (next == -1 || i < next)) next = i;
        }
        int from = lastBreak + 1;
        int to = next >= 0 ? end + (next - end) : source.length();
        return source.substring(from, Math.max(from, to)).replaceAll("\\s+", " ").trim();
    }

    private static LocalDate suggestDate(LocalDate now, Interval interval) {
        if ("week".equals(interval.unit)) return now.plusDays((long) Math.floor(interval.lower * 7));
        if ("year".equals(interval.unit)) return now.plusMonths((long) Math.floor(interval.lower * 12));
        if (interval.lower == Math.rint(interval.lower)) return now.plusMonths((long) interval.lower);
        return now.plusDays((long) Math.floor(interval.lower * 30));
    }

    private static String clip(String s, int max) {
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    private static String detectKind(String text, String fileName) {
        String hay = (fileName == null ? "" : fileName) + "\n" + text;
        if (hay.trim().isEmpty()) return "OTHER";
        if (OFFICE_RECORD.matcher(text).find()) return "OTHER";
        for (Kinds k : KIND_PATTERNS) if (k.re().matcher(hay).find()) return k.kind();
        return "OTHER";
    }

    private static boolean needsFollowUp(String conclusion) {
        if (conclusion == null || conclusion.isBlank()) return false;
        if (NORMAL_PHRASES.matcher(conclusion).find()) return false;
        return FOLLOW_UP_WORDS.matcher(conclusion).find();
    }

    private static String firstGroup(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    private JsonNode extractJson(String answer) {
        if (answer == null) return json.createObjectNode();
        int start = answer.indexOf('{');
        int end = answer.lastIndexOf('}');
        if (start < 0 || end <= start) return json.createObjectNode();
        try {
            return json.readTree(answer.substring(start, end + 1));
        } catch (Exception e) {
            return json.createObjectNode();
        }
    }
}
