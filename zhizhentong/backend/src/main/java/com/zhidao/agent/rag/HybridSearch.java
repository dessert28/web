package com.zhidao.agent.rag;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 混合检索：BM25 + 向量双路召回 + RRF(k=60) 融合，
 * 含 Stage-1 同义扩展召回与 Stage-2 确定性重排（对照 search.ts）。
 */
@Service
public class HybridSearch {

    public static final double VECTOR_MIN_SIMILARITY_HASH = 0.08;
    public static final double VECTOR_MIN_SIMILARITY_API = 0.35;

    private record SynRule(Pattern pattern, String replacement) {
    }

    private static final List<SynRule> RERANK_SYNONYMS = List.of(
            new SynRule(Pattern.compile("拉肚子|拉稀|水样便"), "腹泻 口服补液"),
            new SynRule(Pattern.compile("高压"), "收缩压 血压 高血压"),
            new SynRule(Pattern.compile("低压"), "舒张压 血压 高血压"),
            new SynRule(Pattern.compile("抽风|惊厥"), "抽搐 发热"),
            new SynRule(Pattern.compile("小孩|宝宝|小儿|婴儿|孩子"), "儿童 儿科"),
            new SynRule(Pattern.compile("发高?烧|高烧"), "高热 发热"),
            new SynRule(Pattern.compile("睡不着|早醒|天没亮就醒"), "失眠 入睡困难 睡眠"),
            new SynRule(Pattern.compile("葡萄糖|血糖仪"), "空腹血糖 血糖"),
            new SynRule(Pattern.compile("坏胆固醇"), "低密度脂蛋白 LDL 血脂 胆固醇"),
            new SynRule(Pattern.compile("拍片|B\\s*超|彩超", Pattern.CASE_INSENSITIVE), "CT 超声 检查"),
            new SynRule(Pattern.compile("别的医院|换家医院|外地医院"), "外院 跨院 重复检查"),
            new SynRule(Pattern.compile("眼睛.*干|眼干"), "干眼 眼科"),
            new SynRule(Pattern.compile("黑虫|飘来飘去|黑影"), "飞蚊症 眼前黑影 眼科"),
            new SynRule(Pattern.compile("摔倒|滑倒"), "跌倒 老年人 骨折"),
            new SynRule(Pattern.compile("喘气|喘不上|发闷"), "胸闷 呼吸困难 心慌"),
            new SynRule(Pattern.compile("心跳.{0,4}跳|扑通|心慌"), "心悸 心慌 胸闷 心血管"),
            new SynRule(Pattern.compile("打喷嚏|流鼻涕|流清涕"), "鼻炎 过敏性鼻炎 流清涕"),
            new SynRule(Pattern.compile("大便黑|黑糊糊.*大便|柏油.*便"), "黑便 消化"),
            new SynRule(Pattern.compile("起.{0,4}疙瘩|风疙瘩|红疹|风团"), "皮疹 过敏 荨麻疹 风团"),
            new SynRule(Pattern.compile("青霉素|药物过敏"), "过敏 过敏史 用药安全"),
            new SynRule(Pattern.compile("水泡|火烧"), "带状疱疹 水疱"),
            new SynRule(Pattern.compile("降压片"), "降压药 血压"),
            new SynRule(Pattern.compile("大便带血"), "血便 腹泻"),
            new SynRule(Pattern.compile("头疼"), "头痛"),
            new SynRule(Pattern.compile("肚子疼|胃疼|胃口.{0,3}疼"), "腹痛 胃痛"),
            new SynRule(Pattern.compile("消炎药"), "抗生素"),
            new SynRule(Pattern.compile("化验单|体检单"), "化验 检查"),
            new SynRule(Pattern.compile("血色素"), "血红蛋白 贫血"),
            new SynRule(Pattern.compile("肝上油多|脂肪浸润"), "脂肪肝"),
            new SynRule(Pattern.compile("小石头|小肉疙瘩"), "胆囊结石 胆囊息肉"),
            new SynRule(Pattern.compile("大姨妈"), "月经 痛经"),
            new SynRule(Pattern.compile("嗡嗡响|听不清"), "耳鸣 听力下降"),
            new SynRule(Pattern.compile("小便.{0,6}(?:刺痛|烧灼)|潜血"), "尿频 尿痛 血尿 尿常规"),
            new SynRule(Pattern.compile("去医院前|看病前|就诊前|准备什么|要带什么|带什么材料"),
                    "就诊准备 材料 化验单")
    );

    private final Bm25Search bm25;
    private final EmbeddingService embedding;

    @Autowired
    public HybridSearch(Bm25Search bm25, EmbeddingService embedding) {
        this.bm25 = bm25;
        this.embedding = embedding;
    }

    public HybridSearch(Bm25Search bm25) {
        this(bm25, new EmbeddingService());
    }

    public static String expandQuerySynonyms(String query) {
        String q = query == null ? "" : query;
        List<String> extra = new ArrayList<>();
        for (SynRule r : RERANK_SYNONYMS) {
            if (r.pattern().matcher(q).find()) extra.add(r.replacement());
        }
        String tail = String.join(" ", extra);
        return tail.isEmpty() ? q : q + " " + tail;
    }

    public List<Bm25Search.SearchHit> searchWithSynonyms(String query, int limit) {
        List<Bm25Search.SearchHit> rawHits = bm25.search(query, limit);
        String expanded = expandQuerySynonyms(query);
        if (expanded.equals(query)) return rawHits;
        List<Bm25Search.SearchHit> expHits = bm25.search(expanded, limit);
        if (expHits.isEmpty()) return rawHits;

        Map<String, Object[]> byId = new LinkedHashMap<>();
        for (Bm25Search.SearchHit h : rawHits) {
            Set<String> terms = new LinkedHashSet<>(h.getMatchedTerms());
            byId.put(h.getDoc().getDocId(), new Object[]{h.getDoc(), Math.min(1.0, h.getScore() + 0.05), terms});
        }
        for (Bm25Search.SearchHit h : expHits) {
            double scaled = Math.round(h.getScore() * 0.9 * 100.0) / 100.0;
            Object[] existing = byId.get(h.getDoc().getDocId());
            if (existing != null) {
                existing[1] = Math.min(1.0, Math.max((Double) existing[1], scaled));
                @SuppressWarnings("unchecked")
                Set<String> terms = (Set<String>) existing[2];
                terms.addAll(h.getMatchedTerms());
            } else {
                byId.put(h.getDoc().getDocId(), new Object[]{h.getDoc(), scaled, new LinkedHashSet<>(h.getMatchedTerms())});
            }
        }
        List<Object[]> rows = new ArrayList<>(byId.values());
        rows.sort((a, b) -> Double.compare((Double) b[1], (Double) a[1]));
        List<Bm25Search.SearchHit> out = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, rows.size()); i++) {
            Object[] row = rows.get(i);
            @SuppressWarnings("unchecked")
            Set<String> terms = (Set<String>) row[2];
            out.add(new Bm25Search.SearchHit((KbDoc) row[0],
                    Math.round((Double) row[1] * 100.0) / 100.0,
                    new ArrayList<>(terms).subList(0, Math.min(8, terms.size()))));
        }
        return out;
    }

    public List<Bm25Search.SearchHit> rerankHits(String query, List<Bm25Search.SearchHit> candidates, int limit) {
        if (candidates == null || candidates.isEmpty() || limit <= 0) return List.of();
        if (candidates.size() == 1) return candidates.subList(0, Math.min(limit, candidates.size()));
        String expanded = expandQuerySynonyms(query);
        String expandedLower = expanded.toLowerCase(Locale.ROOT);
        Set<String> qTokenSet = new LinkedHashSet<>(Bm25Search.tokenize(expanded));

        record Scored(Bm25Search.SearchHit hit, int idx, double combined, List<String> extra) {
        }
        List<Scored> scored = new ArrayList<>();
        for (int idx = 0; idx < candidates.size(); idx++) {
            Bm25Search.SearchHit hit = candidates.get(idx);
            double rankNorm = 1 - (double) idx / (candidates.size() - 1);
            double rawStage1 = Math.max(0, Math.min(1, hit.getScore()));
            double stage1Score = rawStage1 * (0.6 + 0.4 * rankNorm);
            List<String> matchedExtra = new ArrayList<>();

            double tagHitSum = 0;
            List<String> tags = hit.getDoc().getTags() == null ? List.of() : hit.getDoc().getTags();
            for (String tag : tags) {
                if (tag == null) continue;
                String lower = tag.toLowerCase(Locale.ROOT);
                if (expandedLower.contains(lower)) {
                    tagHitSum += 1;
                    matchedExtra.add(tag);
                    continue;
                }
                List<String> tagTokens = Bm25Search.tokenize(tag);
                if (!tagTokens.isEmpty()) {
                    long overlap = tagTokens.stream().filter(qTokenSet::contains).count();
                    double ratio = (double) overlap / tagTokens.size();
                    if (ratio >= 0.5) {
                        tagHitSum += 0.6 * ratio;
                        matchedExtra.add(tag);
                    }
                }
            }
            double tagScore = tags.isEmpty() ? 0 : Math.min(1, tagHitSum / Math.min(tags.size(), 2.5));

            Set<String> titleTokens = new LinkedHashSet<>(Bm25Search.tokenize(hit.getDoc().getTitle()));
            List<String> titleHits = titleTokens.stream().filter(qTokenSet::contains).toList();
            double titleScore = titleTokens.isEmpty() ? 0 : (double) titleHits.size() / titleTokens.size();
            matchedExtra.addAll(titleHits);

            List<String> depts = hit.getDoc().getDepartments() == null ? List.of() : hit.getDoc().getDepartments();
            boolean deptMatch = depts.stream().anyMatch(dept -> dept != null
                    && (expandedLower.contains(dept.toLowerCase(Locale.ROOT))
                    || ("全科医学科".equals(dept) && expandedLower.contains("全科"))));
            double combined = 0.5 * stage1Score + 0.25 * tagScore + 0.15 * titleScore + (deptMatch ? 0.1 : 0);
            scored.add(new Scored(hit, idx, combined, matchedExtra));
        }
        scored.sort((a, b) -> {
            int cmp = Double.compare(b.combined, a.combined);
            return cmp != 0 ? cmp : Integer.compare(a.idx, b.idx);
        });
        List<Scored> top = scored.subList(0, Math.min(limit, scored.size()));
        double maxCombined = top.get(0).combined;
        double denom = Math.max(maxCombined, 0.55);
        List<Bm25Search.SearchHit> out = new ArrayList<>();
        for (Scored item : top) {
            double norm = denom > 1e-9
                    ? Math.round(Math.min(1, Math.max(0, item.combined / denom)) * 100.0) / 100.0
                    : item.hit.getScore();
            Set<String> merged = new LinkedHashSet<>(item.hit.getMatchedTerms());
            merged.addAll(item.extra);
            out.add(new Bm25Search.SearchHit(item.hit.getDoc(), norm,
                    new ArrayList<>(merged).subList(0, Math.min(8, merged.size()))));
        }
        return out;
    }

    public List<Bm25Search.SearchHit> search(String query, int limit) {
        return search(query, limit, true);
    }

    public List<Bm25Search.SearchHit> search(String query, int limit, boolean rerank) {
        int candidateLimit = Math.max(limit, 10);
        List<Bm25Search.SearchHit> bm = rerank
                ? searchWithSynonyms(query, candidateLimit)
                : bm25.search(query, Math.max(limit, 8));

        List<KbDoc> docs = bm25.docs();
        List<Bm25Search.SearchHit> vectorHits = new ArrayList<>();
        if (!docs.isEmpty()) {
            EmbeddingService.EmbeddingResult qRes = embedding.embed(query);
            List<EmbeddingService.EmbeddingResult> docVecs = embedding.embedBatch(
                    docs.stream().map(d -> docText(d)).toList());
            double threshold = "api".equals(qRes.source())
                    ? VECTOR_MIN_SIMILARITY_API : VECTOR_MIN_SIMILARITY_HASH;
            record VHit(KbDoc doc, double sim) {
            }
            List<VHit> vh = new ArrayList<>();
            for (int i = 0; i < docs.size(); i++) {
                if (i >= docVecs.size()) break;
                double sim = EmbeddingService.cosine(qRes.vector(), docVecs.get(i).vector());
                if (sim >= threshold) vh.add(new VHit(docs.get(i), sim));
            }
            vh.sort(Comparator.comparingDouble(VHit::sim).reversed());
            for (int i = 0; i < Math.min(candidateLimit, vh.size()); i++) {
                vectorHits.add(new Bm25Search.SearchHit(vh.get(i).doc(), vh.get(i).sim(), List.of()));
            }
        }

        List<Bm25Search.SearchHit> candidates;
        if (vectorHits.isEmpty()) {
            candidates = bm;
        } else {
            Map<String, List<RrfFusion.Ranked>> lists = new LinkedHashMap<>();
            lists.put("bm25", bm.stream().map(h -> new RrfFusion.Ranked(h.getDoc().getDocId(), h.getScore())).toList());
            lists.put("vector", vectorHits.stream().map(h -> new RrfFusion.Ranked(h.getDoc().getDocId(), h.getScore())).toList());
            List<RrfFusion.Fused> fused = RrfFusion.fuse(lists);
            Map<String, Bm25Search.SearchHit> byId = new LinkedHashMap<>();
            for (Bm25Search.SearchHit h : bm) byId.put(h.getDoc().getDocId(), h);
            for (Bm25Search.SearchHit h : vectorHits) {
                byId.putIfAbsent(h.getDoc().getDocId(), h);
            }
            candidates = fused.stream().map(f -> byId.get(f.docId())).filter(java.util.Objects::nonNull).toList();
        }
        if (rerank && candidates.size() > 1) return rerankHits(query, candidates, limit);
        return candidates.subList(0, Math.min(limit, candidates.size()));
    }

    public List<Bm25Search.SearchHit> search(String query) {
        return search(query, 5);
    }

    private static String docText(KbDoc doc) {
        String tags = doc.getTags() == null ? "" : String.join(" ", doc.getTags());
        return doc.getTitle() + " " + doc.getContent() + " " + tags;
    }
}
