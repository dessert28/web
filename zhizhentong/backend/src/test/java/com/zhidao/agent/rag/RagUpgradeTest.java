package com.zhidao.agent.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RagUpgradeTest {

    private KnowledgeBase kb;
    private HybridSearch hybrid;

    @BeforeEach
    void setUp() {
        kb = new KnowledgeBase(new ObjectMapper());
        kb.load();
        hybrid = new HybridSearch(new Bm25Search(kb), new EmbeddingService());
    }

    @Test
    @DisplayName("知识库含 kb-021~kb-045，共 45 条且 docId 唯一")
    void kbSizeAndUnique() {
        assertEquals(45, kb.size());
        assertEquals(45, kb.getDocs().stream().map(KbDoc::getDocId).distinct().count());
        assertTrue(kb.getDocs().stream().anyMatch(d -> "kb-045".equals(d.getDocId())));
    }

    @Test
    @DisplayName("无 Key 哈希向量稳定、L2 归一化且维度 512")
    void hashEmbeddingStable() {
        EmbeddingService svc = new EmbeddingService();
        var a = svc.embed("空腹血糖偏高");
        var b = svc.embed("空腹血糖偏高");
        assertArrayEquals(a.vector(), b.vector());
        assertEquals("hash", a.source());
        assertEquals(512, a.vector().length);
        double norm = 0;
        for (double x : a.vector()) norm += x * x;
        assertEquals(1.0, norm, 1e-6);
        assertEquals(1.0, EmbeddingService.cosine(a.vector(), b.vector()), 1e-6);
    }

    @Test
    @DisplayName("RRF 只看排名：两路都靠前的文档胜出，单路命中也保留")
    void rrfFusesRanks() {
        var fused = RrfFusion.fuse(Map.of(
                "bm25", List.of(new RrfFusion.Ranked("a", 0.9), new RrfFusion.Ranked("b", 0.5)),
                "vector", List.of(new RrfFusion.Ranked("a", 0.8), new RrfFusion.Ranked("c", 0.7))));
        assertEquals("a", fused.get(0).docId());
        assertEquals(3, fused.size());
        assertTrue(fused.stream().anyMatch(f -> "c".equals(f.docId())));
        assertTrue(fused.stream().anyMatch(f -> "b".equals(f.docId())));
        assertEquals(1, fused.get(0).ranks().get("bm25"));
        assertEquals(1, fused.get(0).ranks().get("vector"));
    }

    @Test
    @DisplayName("混合检索：口语同义扩展可召回腹泻条目，重排分数归一到 0-1")
    void hybridSynonymAndRerank() {
        var hits = hybrid.searchWithSynonyms("我拉肚子好几天了", 10);
        assertFalse(hits.isEmpty());
        assertTrue(hits.stream().anyMatch(h -> h.getDoc().getDocId().equals("kb-014")
                || h.getDoc().getContent().contains("口服补液")
                || h.getDoc().getTitle().contains("腹泻")));
        for (var h : hybrid.search("体检空腹血糖 6.8 准备什么", 5)) {
            assertTrue(h.getScore() >= 0 && h.getScore() <= 1.0);
        }
    }

    @Test
    @DisplayName("检索词用纯问题：混合检索能命中 kb-005/kb-001 准备建议")
    void hybridMatchesPreparationDocs() {
        var hits = hybrid.search("体检空腹血糖 6.8 去医院前要准备什么", 5);
        assertFalse(hits.isEmpty());
        assertTrue(hits.get(0).getScore() >= 0.5);
        assertTrue(hits.stream().anyMatch(h -> h.getDoc().getDocId().equals("kb-001")
                || h.getDoc().getDocId().equals("kb-005")));
    }
}
