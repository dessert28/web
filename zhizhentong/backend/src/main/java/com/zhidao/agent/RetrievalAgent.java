package com.zhidao.agent;

import com.zhidao.agent.contract.AgentEvent;
import com.zhidao.agent.contract.AgentOutput;
import com.zhidao.agent.contract.RetrievalPayload;
import com.zhidao.agent.rag.Bm25Search;
import com.zhidao.agent.rag.HybridSearch;
import com.zhidao.agent.rag.KbDoc;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Retrieval Agent：BM25/混合检索、自纠改写、抽取式/生成式作答与逐句接地检查。 */
@Slf4j
@Component
public class RetrievalAgent {

    private static final int MAX_EXPAND_ROUNDS = 2;
    private static final double EVIDENCE_TOP_SCORE = 0.75;
    private static final int EVIDENCE_MIN_DOCS = 2;
    private static final int SNIPPET_LEN = 120;

    private static final List<Synonym> SYNONYMS = List.of(
            new Synonym(Pattern.compile("血糖|糖尿"), "血糖 空腹血糖"),
            new Synonym(Pattern.compile("血压|高压|低压"), "血压 血压偏高"),
            new Synonym(Pattern.compile("头晕|眩晕|晕"), "头晕 眩晕"),
            new Synonym(Pattern.compile("肚子|腹部|胃不舒|胃疼|胃痛"), "腹痛 上腹部疼痛"),
            new Synonym(Pattern.compile("咳嗽|咳"), "咳嗽 咳痰"),
            new Synonym(Pattern.compile("过敏"), "过敏 过敏史 药物过敏"),
            new Synonym(Pattern.compile("检查|化验|报告"), "检查 化验 重复检查"),
            new Synonym(Pattern.compile("挂号|就诊|看病|准备"), "就诊准备 材料"),
            new Synonym(Pattern.compile("复诊|随访|复查"), "复诊 慢性病")
    );

    private static final Pattern ACTION_WORD = Pattern.compile("建议|需要|应|可以|带上|记录|告知|就诊");
    private static final Pattern PREP_QUERY = Pattern.compile("准备|带什么|携带|注意|材料|清单");
    private static final Pattern PREP_SENTENCE = Pattern.compile("就诊前|准备|携带|带上|记录|材料|化验单|病历|清单");
    private static final Pattern SENTENCE_SPLIT = Pattern.compile("[。；]");
    private static final Pattern PROHIBITION = Pattern.compile(
            "(?:不要|不应|不可|切勿|切忌|禁止|避免|严禁|勿|请勿)(?:自行|擅自|盲目|急于|立即|长期|连续)*([\\u4e00-\\u9fa5A-Za-z0-9]{2,8})");
    private static final Pattern NEGATION = Pattern.compile(
            "(?:不要|不应|不可|切勿|切忌|禁止|避免|严禁|勿|请勿|不宜|不能|不建议|别|切莫)");
    private static final Pattern DOCTOR_CONDITIONAL = Pattern.compile(
            "是否|由[^，,；;]{0,6}(?:医生|医师|大夫|药师|麻醉师)|遵医嘱");
    private static final Set<String> STOP_TARGETS = Set.of(
            "同时", "因为", "一次", "必要", "过度", "随意", "这样", "那样",
            "其他", "以下", "上述", "任何", "所有", "有些", "只凭");
    private static final Pattern NUMERIC_UNIT = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*(mmol/L|mmHg|μmol/L|umol/L|℃|mg|ml|U/L|g/L|次/分|mm|cm|kg|%|小时|天|周|个月|分钟)");

    private record Synonym(Pattern pattern, String replacement) {
    }

    private final HybridSearch hybrid;
    private final Bm25Search legacy;

    @Autowired
    public RetrievalAgent(HybridSearch hybrid) {
        this.hybrid = hybrid;
        this.legacy = null;
    }

    public RetrievalAgent(Bm25Search search) {
        this.legacy = search;
        this.hybrid = null;
    }

    public String expandQuery(String raw, int round) {
        if (round >= MAX_EXPAND_ROUNDS) return raw;
        String out = raw;
        for (Synonym s : SYNONYMS) out = s.pattern().matcher(out).replaceAll(s.replacement());
        return out;
    }

    private List<Bm25Search.SearchHit> search(String query, int limit) {
        return hybrid != null ? hybrid.search(query, limit) : legacy.search(query, limit);
    }

    private List<String> pickSentences(Bm25Search.SearchHit hit, int maxSentences, String query, boolean enhanced) {
        String[] sentences = SENTENCE_SPLIT.split(hit.getDoc().getContent());
        List<String> candidates = new ArrayList<>();
        for (String s : sentences) {
            String trimmed = s.trim();
            if (trimmed.length() >= 8) candidates.add(trimmed);
        }
        if (candidates.isEmpty()) return List.of();
        List<String> terms = hit.getMatchedTerms();
        boolean prep = enhanced && query != null && PREP_QUERY.matcher(query).find();
        record Scored(String s, int score, int hitCount) {
        }
        List<Scored> scored = new ArrayList<>();
        for (String s : candidates) {
            int hitCount = 0;
            for (String t : terms) if (s.contains(t)) hitCount++;
            int action = ACTION_WORD.matcher(s).find() ? 1 : 0;
            int prepBonus = prep && PREP_SENTENCE.matcher(s).find() ? 2 : 0;
            scored.add(new Scored(s, hitCount * 2 + action + prepBonus, hitCount));
        }
        List<Scored> relevant = new ArrayList<>();
        for (Scored x : scored) if (x.hitCount() > 0) relevant.add(x);
        if (relevant.isEmpty()) return List.of();
        relevant.sort((a, b) -> Integer.compare(b.score(), a.score()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(maxSentences, relevant.size()); i++) out.add(relevant.get(i).s());
        return out;
    }

    private List<String> pickSentences(Bm25Search.SearchHit hit, int maxSentences) {
        return pickSentences(hit, maxSentences, "", false);
    }

    /** 旧版接地检查（兼容旧测试）。 */
    public GroundingResult groundingCheck(String answer, List<RetrievalPayload.Source> sources) {
        String[] sentences = answer.split("。");
        StringBuilder corpus = new StringBuilder();
        for (RetrievalPayload.Source s : sources) corpus.append(s.getSnippet());
        List<String> kept = new ArrayList<>();
        int removed = 0;
        for (String s : sentences) {
            if (s.trim().isEmpty()) continue;
            List<String> grams = new ArrayList<>();
            for (int i = 0; i < s.length() - 1; i++) grams.add(s.substring(i, i + 2));
            if (grams.isEmpty()) {
                kept.add(s);
                continue;
            }
            int found = 0;
            for (String g : grams) if (corpus.indexOf(g) >= 0) found++;
            if ((double) found / grams.size() >= 0.5) kept.add(s);
            else removed++;
        }
        return new GroundingResult(String.join("。", kept), removed);
    }

    /** 新版三层接地检查：极性反转、数值接地、bigram 覆盖率 ≥0.45。 */
    public GroundingResult groundingCheck(String answer, List<RetrievalPayload.Source> sources, String userQuery) {
        String[] sentences = answer.split("[。！？；\\n]+");
        StringBuilder corpusSb = new StringBuilder();
        for (RetrievalPayload.Source s : sources) corpusSb.append(s.getSnippet());
        String corpus = corpusSb.toString();
        List<String> targets = prohibitedTargets(corpus);
        String strippedCorpus = stripForOverlap(corpus);
        List<String> kept = new ArrayList<>();
        int removed = 0;
        for (String raw : sentences) {
            String s = raw.trim();
            if (s.isEmpty()) continue;
            if (hasPolarityFlip(s, targets) || hasFabricatedMeasurement(s, corpus, userQuery)) {
                removed++;
                continue;
            }
            String clean = stripForOverlap(s);
            List<String> grams = new ArrayList<>();
            for (int i = 0; i < clean.length() - 1; i++) grams.add(clean.substring(i, i + 2));
            if (grams.isEmpty()) {
                kept.add(s);
                continue;
            }
            int found = 0;
            for (String g : grams) if (strippedCorpus.contains(g)) found++;
            if ((double) found / grams.size() >= 0.45) kept.add(s);
            else removed++;
        }
        return new GroundingResult(String.join("。", kept), removed);
    }

    private static List<String> prohibitedTargets(String corpus) {
        Set<String> targets = new LinkedHashSet<>();
        Matcher m = PROHIBITION.matcher(corpus);
        while (m.find()) {
            String raw = m.group(1);
            if (raw == null) continue;
            for (String part : raw.split("[或与及]")) {
                String t = part.trim();
                if (t.length() < 2 || STOP_TARGETS.contains(t)) continue;
                targets.add(t);
            }
        }
        return new ArrayList<>(targets);
    }

    private static boolean hasPolarityFlip(String sentence, List<String> targets) {
        if (targets.isEmpty()) return false;
        for (String clause : sentence.split("[，,；;]")) {
            if (clause.trim().isEmpty() || DOCTOR_CONDITIONAL.matcher(clause).find()) continue;
            for (String target : targets) {
                int idx = clause.indexOf(target);
                if (idx < 0) continue;
                if (!NEGATION.matcher(clause.substring(0, idx)).find()) return true;
            }
        }
        return false;
    }

    private static boolean hasFabricatedMeasurement(String sentence, String corpus, String userQuery) {
        Matcher m = NUMERIC_UNIT.matcher(sentence);
        while (m.find()) {
            String num = m.group(1);
            String unit = m.group(2);
            if (unit == null || unit.equalsIgnoreCase("umol/L")) {
                unit = "μmol/L";
            }
            Pattern paired = Pattern.compile("(?<![\\d.])" + Pattern.quote(num)
                    + "(?:[^。；，,;、\\n]{0,15})?" + Pattern.quote(unit), Pattern.CASE_INSENSITIVE);
            if (paired.matcher(corpus).find()) continue;
            if (userQuery != null && Pattern.compile("(?<![\\d.])" + Pattern.quote(num) + "(?!\\d|\\.\\d)")
                    .matcher(userQuery).find()) continue;
            return true;
        }
        return false;
    }

    private static String stripForOverlap(String text) {
        return text.replaceAll("[^\\u4e00-\\u9fa5A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }

    public record GroundingResult(String answer, int removed) {
    }

    public AgentOutput<RetrievalPayload> run(String text, BiFunction<String, Integer, String> rewriteFn) {
        return doRun(text, text, rewriteFn, null, legacy != null);
    }

    public AgentOutput<RetrievalPayload> run(String question, String text, Map<String, Object> facts,
                                             BiFunction<String, Integer, String> rewriteFn,
                                             BiFunction<String, List<RetrievalPayload.Source>, String> synthesizeFn) {
        return doRun(question == null || question.isBlank() ? text : question, text, rewriteFn,
                synthesizeFn, legacy != null);
    }

    private AgentOutput<RetrievalPayload> doRun(String question, String text,
                                                BiFunction<String, Integer, String> rewriteFn,
                                                BiFunction<String, List<RetrievalPayload.Source>, String> synthesizeFn,
                                                boolean legacyFormat) {
        long started = System.currentTimeMillis();
        List<AgentEvent> events = new ArrayList<>();
        List<String> refinedQueries = new ArrayList<>();
        String query = question;
        events.add(AgentEvent.toolCall("hybrid_search", Map.of("query", query, "limit", 5)));
        List<Bm25Search.SearchHit> hits = search(query, 5);
        int roundsUsed = 0;
        while (!isSufficient(hits) && roundsUsed < MAX_EXPAND_ROUNDS) {
            roundsUsed++;
            String next = null;
            if (rewriteFn != null) {
                try {
                    next = rewriteFn.apply(query, roundsUsed);
                } catch (Exception e) {
                    log.warn("[检索] LLM 改写失败，退回规则改写: {}", e.getMessage());
                }
            }
            String expanded = next != null ? next : expandQuery(query, roundsUsed);
            if (expanded.equals(query)) break;
            query = expanded;
            refinedQueries.add(query);
            events.add(AgentEvent.retry("证据不足，已扩展检索词", "retrieval", "retrieval", roundsUsed));
            hits = search(query, 5);
        }

        List<RetrievalPayload.Source> sources = new ArrayList<>();
        List<RetrievalPayload.Source> fullSources = new ArrayList<>();
        for (Bm25Search.SearchHit h : hits) {
            KbDoc doc = h.getDoc();
            String content = doc.getContent();
            sources.add(RetrievalPayload.Source.builder()
                    .docId(doc.getDocId()).title(doc.getTitle())
                    .snippet(content.substring(0, Math.min(SNIPPET_LEN, content.length())))
                    .score(h.getScore()).build());
            fullSources.add(RetrievalPayload.Source.builder()
                    .docId(doc.getDocId()).title(doc.getTitle())
                    .snippet(content).score(h.getScore()).build());
        }
        boolean lowEvidence = !isSufficient(hits);
        if (hits.isEmpty()) {
            events.add(AgentEvent.caveat(
                    "未检索到相关资料，无法给出有依据的回答。建议咨询医生或到门诊导诊台询问。"));
            return AgentOutput.<RetrievalPayload>builder()
                    .status(AgentOutput.FAILED)
                    .payload(RetrievalPayload.builder()
                            .answer("知识库里没有检索到与这个问题直接相关的资料。")
                            .sources(List.of()).roundsUsed(roundsUsed)
                            .refinedQueries(refinedQueries).lowEvidence(true).build())
                    .confidence(0).evidence(List.of()).events(events).build();
        }

        String answer = "";
        int removed = 0;
        if (synthesizeFn != null && !legacyFormat) {
            try {
                String generated = synthesizeFn.apply(question, sources);
                if (generated != null && !generated.isBlank()) {
                    GroundingResult g = groundingCheck(generated, fullSources, question);
                    if (!g.answer().isEmpty()) {
                        answer = g.answer() + "。";
                        removed = g.removed();
                    }
                }
            } catch (Exception e) {
                log.warn("[检索] LLM 生成失败，回退抽取式: {}", e.getClass().getSimpleName());
            }
        }
        if (answer.isEmpty()) {
            List<String> picked = new ArrayList<>();
            int maxTop = legacyFormat ? 2 : 3;
            for (int idx = 0; idx < Math.min(2, hits.size()); idx++) {
                Bm25Search.SearchHit h = hits.get(idx);
                picked.addAll(pickSentences(h, idx == 0 ? maxTop : 2, question, !legacyFormat));
            }
            String raw = picked.isEmpty() ? "" : String.join("。", picked) + "。";
            GroundingResult grounded = legacyFormat
                    ? groundingCheck(raw, sources)
                    : groundingCheck(raw, fullSources, question);
            answer = !grounded.answer().isEmpty() ? grounded.answer() + "。" : raw;
            removed = grounded.removed();
        }
        if (removed > 0) {
            events.add(AgentEvent.caveat("已删除 " + removed + " 句缺乏资料依据的内容。"));
        }
        if (lowEvidence) {
            events.add(AgentEvent.caveat(
                    "本问题检索到的资料较少，以上内容仅供参考，建议以医生意见为准。"));
        }

        Map<String, Object> toolResult = new LinkedHashMap<>();
        toolResult.put("count", sources.size());
        toolResult.put("sources", sources);
        events.add(AgentEvent.toolResult("hybrid_search", true, toolResult));

        List<Map<String, Object>> evidence = new ArrayList<>();
        for (Bm25Search.SearchHit h : hits) {
            evidence.add(Map.of("type", "doc", "id", h.getDoc().getDocId(),
                    "span", List.of(0, h.getDoc().getContent().length())));
        }
        double confidence = lowEvidence ? 0.45 : Math.min(0.85, 0.6 + hits.size() * 0.05);
        confidence = Math.round(confidence * 100.0) / 100.0;
        log.debug("[检索] query={} hits={} rounds={} lowEvidence={} elapsed={}ms",
                query, hits.size(), roundsUsed, lowEvidence, System.currentTimeMillis() - started);
        return AgentOutput.<RetrievalPayload>builder()
                .status(AgentOutput.OK)
                .payload(RetrievalPayload.builder().answer(answer).sources(sources)
                        .roundsUsed(roundsUsed).refinedQueries(refinedQueries)
                        .lowEvidence(lowEvidence).build())
                .confidence(confidence).evidence(evidence).events(events).build();
    }

    public AgentOutput<RetrievalPayload> run(String text) {
        return run(text, (BiFunction<String, Integer, String>) null);
    }

    private boolean isSufficient(List<Bm25Search.SearchHit> hits) {
        return hits.size() >= EVIDENCE_MIN_DOCS && !hits.isEmpty()
                && hits.get(0).getScore() >= EVIDENCE_TOP_SCORE;
    }
}
