package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.agent.rag.Bm25Search;
import com.zhidao.agent.rag.KbDoc;
import com.zhidao.agent.rag.KnowledgeBase;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.KnowledgeDocRequest;
import com.zhidao.entity.KnowledgeDoc;
import com.zhidao.mapper.KnowledgeDocMapper;
import com.zhidao.vo.KnowledgeDocView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 院方知识库服务。
 *
 * <p>负责知识库文档的持久化管理、语义切分计数、失效判定，以及将
 * {@code ACTIVE} 且在有效期内的文档实时同步到 {@link KnowledgeBase}
 * 并触发 {@link Bm25Search#invalidate()} 重建检索索引。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeService {

    /** 允许的文档类型白名单；包含 DISEASE 以支持导诊疾病库的创建与筛选 */
    private static final Set<String> DOC_TYPES = Set.of(
            KnowledgeDoc.TYPE_NOTICE,
            KnowledgeDoc.TYPE_DEPARTMENT_INTRO,
            KnowledgeDoc.TYPE_EXAM_GUIDE,
            KnowledgeDoc.TYPE_MEDICATION_GUIDE,
            KnowledgeDoc.TYPE_DISEASE
    );

    private static final Set<String> STATUSES = Set.of(
            KnowledgeDoc.STATUS_ACTIVE,
            KnowledgeDoc.STATUS_DRAFT,
            KnowledgeDoc.STATUS_EXPIRED
    );

    private static final Set<String> REINDEX_SCOPES = Set.of("ALL", "HOSPITAL");

    private static final long MAX_PAGE_SIZE = 100;
    private static final int SUMMARY_LEN = 120;
    private static final Pattern HEADING_LINE = Pattern.compile("^#{1,6}\\s+.*");

    private final KnowledgeDocMapper docMapper;
    private final KnowledgeBase knowledgeBase;
    private final Bm25Search bm25Search;

    /**
     * 应用启动完成后同步一次动态知识库到内存检索索引。
     *
     * <p>同步失败只记警告，不让知识库初始化拖垮应用启动；后续管理端写入或
     * 重建索引时会再次尝试同步。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        try {
            syncKnowledgeBase();
        } catch (Exception e) {
            log.warn("[知识库] 启动同步动态文档失败: {}", e.getMessage());
        }
    }

    /**
     * 分页查询知识库文档（管理端使用，需 ADMIN 鉴权）。
     *
     * <p>支持院区、科室、文档类型（含 DISEASE 疾病知识）、状态与关键词过滤；
     * keyword 匹配标题/正文/科室。返回列表只带摘要不带正文，page 至少 1，
     * size 限制在 1..100。
     *
     * @param hospitalCode 院区编码，可为空
     * @param department   科室名称，可为空
     * @param docType      文档类型，可为空；非空时忽略大小写匹配
     * @param status       状态，可为空
     * @param keyword      关键词，可为空
     * @param page         页码
     * @param size         每页条数
     * @return 分页文档视图（摘要）
     */
    public PageResult<KnowledgeDocView> page(
            String hospitalCode,
            String department,
            String docType,
            String status,
            String keyword,
            long page,
            long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<KnowledgeDoc> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(KnowledgeDoc::getHospitalCode, hospitalCode.trim());
        }
        if (StringUtils.hasText(department)) {
            qw.eq(KnowledgeDoc::getDepartment, department.trim());
        }
        if (StringUtils.hasText(docType)) {
            qw.eq(KnowledgeDoc::getDocType, docType.trim().toUpperCase());
        }
        if (StringUtils.hasText(status)) {
            qw.eq(KnowledgeDoc::getStatus, status.trim().toUpperCase());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            qw.and(w -> w.like(KnowledgeDoc::getTitle, kw)
                    .or().like(KnowledgeDoc::getContent, kw)
                    .or().like(KnowledgeDoc::getDepartment, kw));
        }
        qw.orderByDesc(KnowledgeDoc::getUpdatedAt)
                .orderByDesc(KnowledgeDoc::getId);

        Page<KnowledgeDoc> result = docMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<KnowledgeDocView> records = result.getRecords().stream()
                .map(this::toListView)
                .toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 查询单篇知识库文档详情（含完整正文）。
     *
     * @param id 文档 id
     * @return 文档详情视图
     * @throws BizException 40400 文档不存在
     */
    public KnowledgeDocView getById(long id) {
        return toDetailView(requireDoc(id));
    }

    /**
     * 新建知识库文档。
     *
     * <p>校验并归一化文档类型（白名单含 DISEASE 疾病知识）、状态与日期后落库；
     * 同一事务内立即同步内存检索库并失效 BM25 缓存。
     *
     * @param req 文档请求
     * @return 新建文档详情视图
     * @throws BizException 40001 文档类型/状态非法
     */
    @Transactional
    public KnowledgeDocView create(KnowledgeDocRequest req) {
        KnowledgeDoc doc = new KnowledgeDoc();
        applyFields(doc, req);
        docMapper.insert(doc);
        syncKnowledgeBase();
        log.info("管理端新建知识库文档 id={} type={} status={}", doc.getId(), doc.getDocType(), doc.getStatus());
        return toDetailView(doc);
    }

    /**
     * 更新知识库文档。
     *
     * <p>文档不存在抛 40400；字段归一与校验同创建；更新后同步检索库。
     *
     * @param id  文档 id
     * @param req 文档请求
     * @return 更新后的文档详情视图
     * @throws BizException 40001 文档类型/状态非法、40400 文档不存在
     */
    @Transactional
    public KnowledgeDocView update(long id, KnowledgeDocRequest req) {
        KnowledgeDoc doc = requireDoc(id);
        applyFields(doc, req);
        docMapper.updateById(doc);
        syncKnowledgeBase();
        log.info("管理端更新知识库文档 id={} type={} status={}", id, doc.getDocType(), doc.getStatus());
        return toDetailView(doc);
    }

    /**
     * 逻辑删除知识库文档。
     *
     * <p>文档不存在抛 40400；删除后同步检索库，使其不再被导诊检索召回。
     *
     * @param id 文档 id
     * @throws BizException 40400 文档不存在
     */
    @Transactional
    public void delete(long id) {
        requireDoc(id);
        docMapper.deleteById(id);
        syncKnowledgeBase();
        log.info("管理端删除知识库文档 id={}", id);
    }

    /**
     * 重建知识库索引并返回统计结果。
     *
     * <p>scope 仅支持 ALL / HOSPITAL（HOSPITAL 必须提供 hospitalCode），否则
     * 抛 40001。DRAFT 跳过；EXPIRED 或 expireAt 已过期的文档标为 EXPIRED 并清除
     * indexedAt；其余有效文档重新计算 chunkCount 与 indexedAt，最后同步内存
     * 检索库。所有更新在同一事务内完成。
     *
     * @param scope        重建范围：ALL / HOSPITAL
     * @param hospitalCode 院区编码，HOSPITAL 范围必填
     * @return 包含 documents/chunks/skippedExpired/startedAt/finishedAt 的统计
     * @throws BizException 40001 范围或院区参数非法
     */
    @Transactional
    public Map<String, Object> reindex(String scope, String hospitalCode) {
        LocalDateTime startedAt = LocalDateTime.now();
        String normalizedScope = StringUtils.hasText(scope) ? scope.trim().toUpperCase() : "ALL";
        if (!REINDEX_SCOPES.contains(normalizedScope)) {
            throw new BizException(40001, "重建范围只能是 ALL 或 HOSPITAL");
        }
        String normalizedHospital = trimToNull(hospitalCode);
        if ("HOSPITAL".equals(normalizedScope) && normalizedHospital == null) {
            throw new BizException(40001, "按院区重建索引时必须指定 hospitalCode");
        }

        LambdaQueryWrapper<KnowledgeDoc> qw = new LambdaQueryWrapper<>();
        if ("HOSPITAL".equals(normalizedScope)) {
            qw.eq(KnowledgeDoc::getHospitalCode, normalizedHospital);
        }
        qw.orderByAsc(KnowledgeDoc::getId);

        List<KnowledgeDoc> docs = docMapper.selectList(qw);
        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();

        int documents = 0;
        int chunks = 0;
        int skippedExpired = 0;

        for (KnowledgeDoc doc : docs) {
            if (KnowledgeDoc.STATUS_DRAFT.equals(doc.getStatus())) {
                continue;
            }
            if (KnowledgeDoc.STATUS_EXPIRED.equals(doc.getStatus())) {
                skippedExpired++;
                continue;
            }
            if (doc.getExpireAt() != null && doc.getExpireAt().isBefore(today)) {
                doc.setStatus(KnowledgeDoc.STATUS_EXPIRED);
                doc.setIndexedAt(null);
                docMapper.updateById(doc);
                skippedExpired++;
                continue;
            }
            int chunkCount = countChunks(doc.getContent());
            doc.setChunkCount(chunkCount);
            doc.setIndexedAt(now);
            docMapper.updateById(doc);
            documents++;
            chunks += chunkCount;
        }

        syncKnowledgeBase();
        LocalDateTime finishedAt = LocalDateTime.now();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("documents", documents);
        result.put("chunks", chunks);
        result.put("skippedExpired", skippedExpired);
        result.put("startedAt", startedAt);
        result.put("finishedAt", finishedAt);
        log.info("管理端重建知识库索引 scope={} hospital={} documents={} chunks={} skippedExpired={}",
                normalizedScope, normalizedHospital, documents, chunks, skippedExpired);
        return result;
    }

    /**
     * 同步有效 ACTIVE 动态文档到内存检索库并清空 BM25 索引缓存。
     *
     * <p>只取 status=ACTIVE 且处于生效期（effectiveFrom 不晚于今天、expireAt
     * 不早于今天）的文档；DISEASE 等所有文档类型一视同仁参与检索。
     */
    public void syncKnowledgeBase() {
        LocalDate today = LocalDate.now();
        List<KnowledgeDoc> activeDocs = docMapper.selectList(
                new LambdaQueryWrapper<KnowledgeDoc>()
                        .eq(KnowledgeDoc::getStatus, KnowledgeDoc.STATUS_ACTIVE)
                        .orderByAsc(KnowledgeDoc::getId));

        List<KbDoc> dynamic = activeDocs.stream()
                .filter(d -> d.getEffectiveFrom() == null || !d.getEffectiveFrom().isAfter(today))
                .filter(d -> d.getExpireAt() == null || !d.getExpireAt().isBefore(today))
                .map(this::toKbDoc)
                .toList();

        knowledgeBase.refreshDynamicDocs(dynamic);
        bm25Search.invalidate();
    }

    /** 按空行或 Markdown 标题切分正文并统计非空分块数（至少 1） */
    int countChunks(String content) {
        if (!StringUtils.hasText(content)) {
            return 1;
        }
        String[] lines = content.split("\\R");
        int count = 0;
        StringBuilder current = new StringBuilder();
        for (String line : lines) {
            if (line.isBlank()) {
                if (!current.isEmpty()) {
                    count++;
                    current.setLength(0);
                }
                continue;
            }
            if (HEADING_LINE.matcher(line.trim()).matches() && !current.isEmpty()) {
                count++;
                current.setLength(0);
            }
            if (!current.isEmpty()) {
                current.append('\n');
            }
            current.append(line);
        }
        if (!current.isEmpty()) {
            count++;
        }
        return Math.max(1, count);
    }

    private void applyFields(KnowledgeDoc doc, KnowledgeDocRequest req) {
        String title = req.title().trim();
        String content = req.content().trim();
        String docType = normalizeDocType(req.docType());
        String status = resolveStatus(req.status(), req.expireAt());

        doc.setTitle(title);
        doc.setDocType(docType);
        doc.setHospitalCode(trimToNull(req.hospitalCode()));
        doc.setDepartment(trimToNull(req.department()));
        doc.setContent(content);
        doc.setStatus(status);
        doc.setEffectiveFrom(req.effectiveFrom());
        doc.setExpireAt(req.expireAt());
        doc.setChunkCount(countChunks(content));
        doc.setIndexedAt(KnowledgeDoc.STATUS_ACTIVE.equals(status) ? LocalDateTime.now() : null);
    }

    private KnowledgeDoc requireDoc(long id) {
        KnowledgeDoc doc = docMapper.selectById(id);
        if (doc == null) {
            throw new BizException(40400, "知识库文档不存在");
        }
        return doc;
    }

    private String normalizeDocType(String docType) {
        String normalized = docType == null ? "" : docType.trim().toUpperCase();
        if (!DOC_TYPES.contains(normalized)) {
            throw new BizException(40001,
                    "文档类型只能是 NOTICE / DEPARTMENT_INTRO / EXAM_GUIDE / MEDICATION_GUIDE / DISEASE");
        }
        return normalized;
    }

    private String resolveStatus(String rawStatus, LocalDate expireAt) {
        String normalized = null;
        if (StringUtils.hasText(rawStatus)) {
            normalized = rawStatus.trim().toUpperCase();
            if (!STATUSES.contains(normalized)) {
                throw new BizException(40001, "文档状态只能是 ACTIVE / DRAFT / EXPIRED");
            }
        }
        if (expireAt != null && expireAt.isBefore(LocalDate.now())) {
            return KnowledgeDoc.STATUS_EXPIRED;
        }
        if (KnowledgeDoc.STATUS_DRAFT.equals(normalized)) {
            return KnowledgeDoc.STATUS_DRAFT;
        }
        if (KnowledgeDoc.STATUS_EXPIRED.equals(normalized)) {
            return KnowledgeDoc.STATUS_EXPIRED;
        }
        return KnowledgeDoc.STATUS_ACTIVE;
    }

    private KbDoc toKbDoc(KnowledgeDoc doc) {
        String source = StringUtils.hasText(doc.getHospitalCode()) ? doc.getHospitalCode() : "院方知识库";
        List<String> departments = StringUtils.hasText(doc.getDepartment())
                ? List.of(doc.getDepartment())
                : List.of();
        List<String> tags = new ArrayList<>();
        if (StringUtils.hasText(doc.getDocType())) {
            tags.add(doc.getDocType());
        }
        if (StringUtils.hasText(doc.getDepartment())) {
            tags.add(doc.getDepartment());
        }
        if (StringUtils.hasText(doc.getHospitalCode())) {
            tags.add(doc.getHospitalCode());
        }
        return new KbDoc(
                "kb-doc-" + doc.getId(),
                source,
                doc.getTitle(),
                doc.getContent(),
                departments,
                tags
        );
    }

    private KnowledgeDocView toListView(KnowledgeDoc doc) {
        return new KnowledgeDocView(
                doc.getId(),
                doc.getTitle(),
                doc.getDocType(),
                doc.getHospitalCode(),
                doc.getDepartment(),
                summarize(doc.getContent()),
                null,
                doc.getStatus(),
                doc.getEffectiveFrom(),
                doc.getExpireAt(),
                doc.getChunkCount(),
                doc.getIndexedAt(),
                doc.getCreatedAt(),
                doc.getUpdatedAt()
        );
    }

    private KnowledgeDocView toDetailView(KnowledgeDoc doc) {
        return new KnowledgeDocView(
                doc.getId(),
                doc.getTitle(),
                doc.getDocType(),
                doc.getHospitalCode(),
                doc.getDepartment(),
                summarize(doc.getContent()),
                doc.getContent(),
                doc.getStatus(),
                doc.getEffectiveFrom(),
                doc.getExpireAt(),
                doc.getChunkCount(),
                doc.getIndexedAt(),
                doc.getCreatedAt(),
                doc.getUpdatedAt()
        );
    }

    private String summarize(String content) {
        if (content == null) {
            return "";
        }
        return content.length() <= SUMMARY_LEN ? content : content.substring(0, SUMMARY_LEN);
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
