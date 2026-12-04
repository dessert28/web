package com.zhidao.agent.rag;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 知识库加载器 —— 对照 frontend/server/rag/kb.ts 的 KB_DOCS。
 *
 * <p>TS 版把 20 条静态数据硬编码在源码里；这里改成从 JSON 资源加载，
 * 内容逐字一致（由迁移脚本从 kb.ts 提取），只是存储形态不同。
 * 这样做的好处：换真实知识库时只换 JSON，不动检索代码。
 *
 * <p>运营后台新增/更新/删除院方文档后，通过 {@link #refreshDynamicDocs(List)}
 * 原子合并静态基线与动态文档，保证线程安全且不丢失静态 20 条基线。
 */
@Slf4j
@Component
public class KnowledgeBase {

    private final ObjectMapper objectMapper;

    private List<KbDoc> staticDocs = Collections.emptyList();
    private volatile List<KbDoc> dynamicDocs = Collections.emptyList();
    private volatile List<KbDoc> docs = Collections.emptyList();

    public KnowledgeBase(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void load() {
        try (InputStream in = new ClassPathResource("kb-docs.json").getInputStream()) {
            staticDocs = Collections.unmodifiableList(
                    objectMapper.readValue(in, new TypeReference<List<KbDoc>>() {}));
            rebuildDocs();
            log.info("[知识库] 加载 {} 条静态文档", staticDocs.size());
        } catch (Exception e) {
            // 知识库是 RAG 的地基，加载失败必须让启动失败 —— 静默降级会让
            // 检索永远返回空，而前端看起来只是"AI 没回答"，极难排查。
            throw new IllegalStateException("无法加载 kb-docs.json", e);
        }
    }

    /** 原子替换动态文档集合并与静态基线合并 */
    public synchronized void refreshDynamicDocs(List<KbDoc> dynamic) {
        this.dynamicDocs = dynamic == null || dynamic.isEmpty()
                ? Collections.emptyList()
                : List.copyOf(dynamic);
        rebuildDocs();
        log.info("[知识库] 同步动态文档 {} 条，合并后共 {} 条", this.dynamicDocs.size(), this.docs.size());
    }

    private synchronized void rebuildDocs() {
        List<KbDoc> combined = new ArrayList<>(staticDocs.size() + dynamicDocs.size());
        combined.addAll(staticDocs);
        combined.addAll(dynamicDocs);
        this.docs = Collections.unmodifiableList(combined);
    }

    public List<KbDoc> getDocs() {
        return docs;
    }

    public int size() {
        return docs.size();
    }
}
