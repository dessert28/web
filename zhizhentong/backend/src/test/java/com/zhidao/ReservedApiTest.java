package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 医生端摘要与知识库接口的安全边界契约测试。
 *
 * <p>锁住两项核心边界：
 * <ul>
 *   <li>医生端摘要 {@code /api/doctor/brief/**} 忽略患者 JWT，只认一次性分享令牌；
 *       无效令牌无论是否携带患者 JWT 均返回 404 + 40401。</li>
 *   <li>知识库管理端点 {@code /api/admin/knowledge/**} 必须经过 ADMIN 鉴权：
 *       未登录 401，普通患者 403。</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReservedApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    /** 种子患者账号的令牌（role=PATIENT） */
    private String patientToken;

    @BeforeEach
    void login() throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"demo\",\"password\":\"demo1234\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        patientToken = json.readTree(body).path("data").path("token").asText();
        assertThat(patientToken).as("登录必须拿到令牌，否则下面的权限断言没有意义").isNotBlank();
    }

    /* ==================== 医生端预问诊摘要边界 ==================== */

    @Test
    @DisplayName("医生端摘要：匿名访问无效 token 返回 404 + 40401")
    void doctorBriefInvalidTokenReturnsNotFound() throws Exception {
        MvcResult r = mvc.perform(get("/api/doctor/brief/whatever"))
                .andExpect(status().isNotFound())
                .andReturn();

        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(r.getResponse().getContentType()).contains("application/json");
        assertThat(json.readTree(body).path("code").asInt()).isEqualTo(40401);
        var data = json.readTree(body).path("data");
        assertThat(data.isMissingNode() || data.isNull()).isTrue();
    }

    @Test
    @DisplayName("医生端摘要：带上患者 JWT 访问无效 token 仍返回 404 + 40401（忽略患者 JWT）")
    void doctorBriefIgnoresPatientJwt() throws Exception {
        MvcResult r = mvc.perform(get("/api/doctor/brief/whatever")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isNotFound())
                .andReturn();

        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(body).path("code").asInt()).isEqualTo(40401);
        var data = json.readTree(body).path("data");
        assertThat(data.isMissingNode() || data.isNull()).isTrue();
    }

    /* ==================== 院方知识库运营权限边界 ==================== */

    @Test
    @DisplayName("知识库列表：未登录 401（放行规则没有被误改成 permitAll）")
    void knowledgeDocumentsRequiresLogin() throws Exception {
        MvcResult r = mvc.perform(get("/api/admin/knowledge/documents"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(body).path("code").asInt()).isEqualTo(40100);
    }

    @Test
    @DisplayName("知识库列表：普通患者账号 403（hasRole('ADMIN')）")
    void knowledgeDocumentsForbiddenForPatient() throws Exception {
        MvcResult r = mvc.perform(get("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andReturn();

        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(body).path("code").asInt()).isEqualTo(40300);
    }

    @Test
    @DisplayName("公开知识库：匿名可读，支持 q 与 department，完整 docId 排最前")
    void publicKbAnonymousRead() throws Exception {
        String all = mvc.perform(get("/api/kb"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode allData = json.readTree(all);
        int total = allData.path("total").asInt();
        assertThat(total).as("静态 45 条 + 院方动态同步文档").isGreaterThanOrEqualTo(45);
        assertThat(allData.path("count").asInt()).isEqualTo(total);
        assertThat(allData.path("docs").size()).isEqualTo(total);
        assertThat(allData.path("departments").toString()).contains("内分泌科");

        String byQuery = mvc.perform(get("/api/kb").param("q", "血糖"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode queryData = json.readTree(byQuery);
        assertThat(queryData.path("count").asInt()).isGreaterThan(0);
        assertThat(queryData.path("docs").get(0).path("docId").asText()).isEqualTo("kb-001");

        String byId = mvc.perform(get("/api/kb").param("q", "kb-002"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(byId).path("docs").get(0).path("docId").asText())
                .isEqualTo("kb-002");

        String byDept = mvc.perform(get("/api/kb").param("department", "内分泌科"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode deptData = json.readTree(byDept);
        int filtered = deptData.path("count").asInt();
        assertThat(filtered).isGreaterThan(0).isLessThan(total);
        assertThat(deptData.path("docs").size()).isEqualTo(filtered);
        deptData.path("docs").forEach(doc ->
                assertThat(doc.path("departments").toString()).contains("内分泌科"));
    }

    @Test
    @DisplayName("知识库上传 / 重建索引：普通患者同样 403，写操作不越权放行")
    void knowledgeWritesForbiddenForPatient() throws Exception {
        mvc.perform(post("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"测试\",\"docType\":\"NOTICE\",\"content\":\"正文\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/admin/knowledge/reindex")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());
    }
}
