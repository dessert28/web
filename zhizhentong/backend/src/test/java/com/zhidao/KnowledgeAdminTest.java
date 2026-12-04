package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.rag.Bm25Search;
import com.zhidao.agent.rag.KnowledgeBase;
import com.zhidao.dto.KnowledgeDocRequest;
import com.zhidao.entity.KnowledgeDoc;
import com.zhidao.mapper.KnowledgeDocMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 院方知识库运营接口集成测试。
 *
 * <p>覆盖：权限边界（401 / 403）、ADMIN 增删改查、多条件分页过滤、
 * 列表脱正文摘要、过期文档在 reindex 时标为 EXPIRED，以及动态文档实时同步进 BM25 检索。
 */
@SpringBootTest
@AutoConfigureMockMvc
class KnowledgeAdminTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private Bm25Search bm25Search;

    @Autowired
    private KnowledgeBase knowledgeBase;

    @Autowired
    private KnowledgeDocMapper docMapper;

    private String patientToken;
    private String adminToken;

    @BeforeEach
    void login() throws Exception {
        patientToken = loginAs("demo", "demo1234");
        adminToken = loginAs("admin", "demo1234");
    }

    private String loginAs(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String token = json.readTree(body).path("data").path("token").asText();
        assertThat(token).isNotBlank();
        return token;
    }

    @Test
    @DisplayName("未登录访问知识库运营接口一律返回 401")
    void unauthenticatedRequestsReturn401() throws Exception {
        MvcResult r = mvc.perform(get("/api/admin/knowledge/documents"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertThat(json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40100);

        mvc.perform(get("/api/admin/knowledge/documents/1"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/admin/knowledge/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"测试\",\"docType\":\"NOTICE\",\"content\":\"正文\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(put("/api/admin/knowledge/documents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"测试\",\"docType\":\"NOTICE\",\"content\":\"正文\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(delete("/api/admin/knowledge/documents/1"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/admin/knowledge/reindex"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("普通患者访问知识库运营接口一律返回 403")
    void patientRequestsReturn403() throws Exception {
        MvcResult r = mvc.perform(get("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andReturn();
        assertThat(json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40300);

        mvc.perform(get("/api/admin/knowledge/documents/1")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"测试\",\"docType\":\"NOTICE\",\"content\":\"正文\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(put("/api/admin/knowledge/documents/1")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"测试\",\"docType\":\"NOTICE\",\"content\":\"正文\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/admin/knowledge/documents/1")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/admin/knowledge/reindex")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("ADMIN 完整 CRUD + 摘要/正文分离 + 实时同步进 Bm25Search")
    void adminCrudAndSearchSync() throws Exception {
        // 兼容 7 参构造验证
        KnowledgeDocRequest compatReq = new KnowledgeDocRequest(
                "兼容构造检查", "NOTICE", null, null, "正文内容", null, null);
        assertThat(compatReq.status()).isNull();

        // 启动时已同步静态 20 条 + data.sql 2 条种子文档
        assertThat(knowledgeBase.size()).isGreaterThanOrEqualTo(22);

        String longContent = "# 磁共振检查前准备\n患者进入高压氧磁共振检查室前需摘除所有金属饰品，并提前三十分钟到放射科登记。\n\n"
                + "## 特殊提示\n" + "装有心脏起搏器或铁磁性植入物者禁止进入高场强检查间，请提前告知技师评估。".repeat(3);

        // 不传 status 字段，默认应为 ACTIVE
        String createBody = json.writeValueAsString(Map.of(
                "title", "高场强磁共振检查特殊须知",
                "docType", "EXAM_GUIDE",
                "hospitalCode", "Z2-JFL",
                "department", "放射科",
                "content", longContent
        ));

        String createdResp = mvc.perform(post("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode created = json.readTree(createdResp).path("data");
        long docId = created.path("id").asLong();
        assertThat(docId).isPositive();
        assertThat(created.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(created.path("chunkCount").asInt()).isEqualTo(2);
        assertThat(created.path("content").asText()).isEqualTo(longContent);

        // 列表只返回 summary（<=120字），不返回 content
        String listResp = mvc.perform(get("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("keyword", "高场强磁共振"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode records = json.readTree(listResp).path("data").path("records");
        assertThat(records.size()).isEqualTo(1);
        JsonNode listed = records.get(0);
        assertThat(listed.path("summary").asText()).hasSize(120);
        assertThat(listed.path("content").isMissingNode() || listed.path("content").isNull()).isTrue();

        // 详情返回完整 content
        String detailResp = mvc.perform(get("/api/admin/knowledge/documents/" + docId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(detailResp).path("data").path("content").asText()).isEqualTo(longContent);

        // 新建文档可被 Bm25Search 检索到
        List<Bm25Search.SearchHit> hits = bm25Search.search("磁共振检查铁磁性植入物", 5);
        assertThat(hits).isNotEmpty();
        assertThat(hits.stream().map(h -> h.getDoc().getDocId()))
                .contains("kb-doc-" + docId);

        // 更新为 DRAFT 并清空 hospitalCode，应从检索索引移出
        String updateToDraft = json.writeValueAsString(Map.of(
                "title", "高场强磁共振检查特殊须知（修订中）",
                "docType", "MEDICATION_GUIDE",
                "content", "修订中正文：请遵医嘱使用造影剂。",
                "status", "DRAFT"
        ));
        String updatedResp = mvc.perform(put("/api/admin/knowledge/documents/" + docId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateToDraft))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode updated = json.readTree(updatedResp).path("data");
        assertThat(updated.path("status").asText()).isEqualTo("DRAFT");
        assertThat(updated.path("docType").asText()).isEqualTo("MEDICATION_GUIDE");
        assertThat(updated.path("hospitalCode").isMissingNode() || updated.path("hospitalCode").isNull()).isTrue();

        assertThat(bm25Search.search("磁共振检查铁磁性植入物", 5).stream()
                .map(h -> h.getDoc().getDocId()))
                .doesNotContain("kb-doc-" + docId);

        // 逻辑删除后详情返回 404
        mvc.perform(delete("/api/admin/knowledge/documents/" + docId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        MvcResult missingResp = mvc.perform(get("/api/admin/knowledge/documents/" + docId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(json.readTree(missingResp.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40400);
    }

    @Test
    @DisplayName("多条件筛选与参数校验")
    void multiConditionFilterAndValidation() throws Exception {
        // 非法 docType 返回 400
        mvc.perform(post("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"测试\",\"docType\":\"INVALID_TYPE\",\"content\":\"正文\"}"))
                .andExpect(status().isBadRequest());

        String id1 = createDoc("骨科术前禁食指导", "EXAM_GUIDE", "Z2-BJ", "骨科", "术前六小时禁食禁水，配合麻醉评估。", "ACTIVE", null);
        String id2 = createDoc("骨科术后镇痛用药草稿", "MEDICATION_GUIDE", "Z2-BJ", "骨科", "术后镇痛药物需按阶梯剂量服用。", "DRAFT", null);
        String id3 = createDoc("神经内科头晕须知", "NOTICE", "Z2-JFL", "神经内科", "头晕发作时请避免突然起身。", "ACTIVE", null);

        try {
            String resp = mvc.perform(get("/api/admin/knowledge/documents")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("hospitalCode", "Z2-BJ")
                            .param("department", "骨科")
                            .param("docType", "EXAM_GUIDE")
                            .param("status", "ACTIVE")
                            .param("keyword", "禁食"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

            JsonNode records = json.readTree(resp).path("data").path("records");
            assertThat(records.size()).isEqualTo(1);
            assertThat(records.get(0).path("id").asText()).isEqualTo(id1);
            assertThat(json.readTree(resp).path("data").path("total").asLong()).isEqualTo(1L);
        } finally {
            deleteDoc(id1);
            deleteDoc(id2);
            deleteDoc(id3);
        }
    }

    @Test
    @DisplayName("过期文档在 /reindex 时被标为 EXPIRED 并移出检索索引")
    void reindexMarksExpiredDocsAndUpdatesStats() throws Exception {
        // 模拟一条历史上创建为 ACTIVE、如今 expireAt 已过期的文档
        KnowledgeDoc expiredActive = new KnowledgeDoc();
        expiredActive.setTitle("已过期门诊入口改造指引");
        expiredActive.setDocType("NOTICE");
        expiredActive.setHospitalCode("Z2-JFL");
        expiredActive.setDepartment("门诊办公室");
        expiredActive.setContent("旧版门诊临时通道入口改造施工指引，施工编号 EXPIRE-9981。");
        expiredActive.setStatus("ACTIVE");
        expiredActive.setEffectiveFrom(LocalDate.now().minusDays(30));
        expiredActive.setExpireAt(LocalDate.now().minusDays(1));
        expiredActive.setChunkCount(1);
        docMapper.insert(expiredActive);

        // 同时验证 POST 传入已过去 expireAt 时直接标为 EXPIRED
        String pastCreatedResp = mvc.perform(post("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "title", "已过时临时通知",
                                "docType", "NOTICE",
                                "content", "历史通知正文",
                                "expireAt", LocalDate.now().minusDays(2).toString()
                        ))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long pastDocId = json.readTree(pastCreatedResp).path("data").path("id").asLong();
        assertThat(json.readTree(pastCreatedResp).path("data").path("status").asText()).isEqualTo("EXPIRED");

        try {
            String reindexResp = mvc.perform(post("/api/admin/knowledge/reindex")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"scope\":\"ALL\"}"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

            JsonNode data = json.readTree(reindexResp).path("data");
            assertThat(data.path("documents").asInt()).isGreaterThanOrEqualTo(2);
            assertThat(data.path("chunks").asInt()).isGreaterThanOrEqualTo(4);
            assertThat(data.path("skippedExpired").asInt()).isGreaterThanOrEqualTo(2);
            assertThat(data.path("startedAt").asText()).isNotBlank();
            assertThat(data.path("finishedAt").asText()).isNotBlank();

            KnowledgeDoc reloaded = docMapper.selectById(expiredActive.getId());
            assertThat(reloaded.getStatus()).isEqualTo("EXPIRED");
            assertThat(reloaded.getIndexedAt()).isNull();

            assertThat(bm25Search.search("EXPIRE-9981", 5).stream()
                    .map(h -> h.getDoc().getDocId()))
                    .doesNotContain("kb-doc-" + expiredActive.getId());
        } finally {
            docMapper.deleteById(expiredActive.getId());
            docMapper.deleteById(pastDocId);
        }
    }

    private String createDoc(String title, String docType, String hospitalCode, String department,
                             String content, String status, LocalDate expireAt) throws Exception {
        var payload = new java.util.LinkedHashMap<String, Object>();
        payload.put("title", title);
        payload.put("docType", docType);
        payload.put("hospitalCode", hospitalCode);
        payload.put("department", department);
        payload.put("content", content);
        payload.put("status", status);
        if (expireAt != null) {
            payload.put("expireAt", expireAt.toString());
        }
        String resp = mvc.perform(post("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(resp).path("data").path("id").asText();
    }

    private void deleteDoc(String id) throws Exception {
        mvc.perform(delete("/api/admin/knowledge/documents/" + id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }
}
