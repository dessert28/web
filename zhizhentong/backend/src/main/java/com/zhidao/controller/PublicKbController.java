package com.zhidao.controller;

import com.zhidao.agent.rag.Bm25Search;
import com.zhidao.agent.rag.KbDoc;
import com.zhidao.agent.rag.KnowledgeBase;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 只读内置循证知识库检索端点：{@code GET /api/kb}。
 *
 * <p>行为对齐参考实现（zhidao/frontend/server/routes/kb.ts）：
 * <ul>
 *   <li>数据源是 RAG 实际使用的 {@link KnowledgeBase}（静态基线 + 院方动态文档）</li>
 *   <li>{@code q} 非空时先走 BM25 排序，再对 docId/title/content/tags 做不区分大小写子串兜底；
 *       完整 docId 精确匹配排在首位</li>
 *   <li>{@code department} 在检索结果之上再过滤</li>
 *   <li>{@code departments} 始终是全量文档的科室去重排序列表，{@code total} 是知识库总数</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/kb")
@RequiredArgsConstructor
public class PublicKbController {

    private final KnowledgeBase knowledgeBase;
    private final Bm25Search bm25Search;

    @GetMapping
    public Map<String, Object> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String department) {
        String query = q == null ? "" : q.trim();
        String dept = department == null ? "" : department.trim();
        List<KbDoc> allDocs = knowledgeBase.getDocs();

        List<KbDoc> docs;
        if (query.isEmpty()) {
            docs = allDocs;
        } else {
            String lowerQ = query.toLowerCase(Locale.ROOT);
            List<KbDoc> exactIdMatches = allDocs.stream()
                    .filter(doc -> doc.getDocId() != null
                            && doc.getDocId().toLowerCase(Locale.ROOT).equals(lowerQ))
                    .toList();
            Set<String> exactIds = new HashSet<>();
            for (KbDoc doc : exactIdMatches) {
                exactIds.add(doc.getDocId());
            }

            List<KbDoc> bm25Docs = new ArrayList<>();
            for (Bm25Search.SearchHit hit : bm25Search.search(query, allDocs.size())) {
                KbDoc doc = hit.getDoc();
                if (doc == null) {
                    continue;
                }
                if (doc.getDocId() != null && exactIds.contains(doc.getDocId())) {
                    continue;
                }
                bm25Docs.add(doc);
            }
            Set<String> seen = new HashSet<>(exactIds);
            for (KbDoc doc : bm25Docs) {
                if (doc.getDocId() != null) {
                    seen.add(doc.getDocId());
                }
            }

            List<KbDoc> otherFallback = new ArrayList<>();
            for (KbDoc doc : allDocs) {
                if (doc.getDocId() != null && seen.contains(doc.getDocId())) {
                    continue;
                }
                if (matchesSubstring(doc, lowerQ)) {
                    otherFallback.add(doc);
                }
            }

            List<KbDoc> merged = new ArrayList<>(exactIdMatches.size() + bm25Docs.size() + otherFallback.size());
            merged.addAll(exactIdMatches);
            merged.addAll(bm25Docs);
            merged.addAll(otherFallback);
            docs = merged;
        }

        if (!dept.isEmpty()) {
            docs = docs.stream()
                    .filter(doc -> doc.getDepartments() != null && doc.getDepartments().contains(dept))
                    .toList();
        }

        Collator collator = Collator.getInstance(Locale.CHINA);
        List<String> departments = allDocs.stream()
                .filter(Objects::nonNull)
                .filter(doc -> doc.getDepartments() != null)
                .flatMap(doc -> doc.getDepartments().stream())
                .filter(Objects::nonNull)
                .distinct()
                .sorted((a, b) -> collator.compare(a, b))
                .toList();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", allDocs.size());
        data.put("count", docs.size());
        data.put("departments", departments);
        data.put("docs", docs);
        return data;
    }

    private static boolean matchesSubstring(KbDoc doc, String needleLower) {
        if (doc == null) {
            return false;
        }
        if (containsIgnoreCase(doc.getDocId(), needleLower)
                || containsIgnoreCase(doc.getTitle(), needleLower)
                || containsIgnoreCase(doc.getContent(), needleLower)) {
            return true;
        }
        if (doc.getTags() != null) {
            for (String tag : doc.getTags()) {
                if (containsIgnoreCase(tag, needleLower)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsIgnoreCase(String value, String needleLower) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needleLower);
    }
}
