package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.LlmConfigService;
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
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 智能辅助诊断（无 Key 规则兜底、权限边界）与导诊疾病知识库集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
class DoctorAiAndKnowledgeTest {

    private static final AtomicLong SEQ = new AtomicLong(System.nanoTime() % 100_000L);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private LlmConfigService llmConfig;

    private String doctorToken;
    private String adminToken;
    private String patientToken;

    @BeforeEach
    void setUp() throws Exception {
        // 测试环境按无 Key 运行，确保走确定性规则分支
        llmConfig.clearRuntime();
        patientToken = login("demo", "demo1234");
        doctorToken = login("doctor", "demo1234");
        adminToken = login("admin", "demo1234");
    }

    private String login(String username, String password) throws Exception {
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
    @DisplayName("AI 辅助诊断：无 Key 返回 RULE 结构、含免责声明；患者 403、未登录 401")
    void aiDiagnosisRuleFallbackAndPermission() throws Exception {
        mvc.perform(post("/api/doctor/patients/1/ai-diagnosis"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/doctor/patients/1/ai-diagnosis")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        String body = mvc.perform(post("/api/doctor/patients/1/ai-diagnosis")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode data = json.readTree(body).path("data");

        assertThat(data.path("source").asText()).isEqualTo("RULE");
        assertThat(data.path("summary").asText()).isNotBlank();
        assertThat(data.path("suggestions").isArray()).isTrue();
        assertThat(data.path("suggestions").size()).isGreaterThan(0);
        assertThat(data.path("suggestedDepartments").isArray()).isTrue();
        assertThat(data.path("suggestedDepartments").toString()).contains("内分泌科");
        assertThat(data.path("alerts").isArray()).isTrue();
        assertThat(data.path("alerts").size()).isGreaterThan(0);
        assertThat(data.path("disclaimer").asText())
                .isEqualTo("以上为 AI 辅助参考，不构成诊断或处方，请结合面诊判断。");
    }

    @Test
    @DisplayName("AI 辅助诊断：非患者用户与不存在用户返回 404")
    void aiDiagnosisRejectsNonPatient() throws Exception {
        // doctor 账号 / admin 账号不是 PATIENT
        String doctorLogin = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"doctor\",\"password\":\"demo1234\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long doctorUserId = json.readTree(doctorLogin).path("data").path("userId").asLong();

        MvcResult nonPatient = mvc.perform(post("/api/doctor/patients/" + doctorUserId + "/ai-diagnosis")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(json.readTree(nonPatient.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40401);

        mvc.perform(post("/api/doctor/patients/999999/ai-diagnosis")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("ADMIN 创建 DISEASE 疾病知识文档并按类型筛选")
    void adminCreatesDiseaseKnowledgeDoc() throws Exception {
        String title = "2型糖尿病疾病知识-" + SEQ.incrementAndGet();
        String content = "2型糖尿病是一种以血糖升高为特征的代谢性疾病，需结合饮食、运动与医嘱用药长期管理。";

        String createBody = mvc.perform(post("/api/admin/knowledge/documents")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "title", title,
                                "docType", "DISEASE",
                                "hospitalCode", "Z2-JFL",
                                "department", "内分泌科",
                                "content", content))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode created = json.readTree(createBody).path("data");
        long docId = created.path("id").asLong();
        assertThat(docId).isPositive();
        assertThat(created.path("docType").asText()).isEqualTo("DISEASE");

        try {
            String listBody = mvc.perform(get("/api/admin/knowledge/documents")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("docType", "DISEASE")
                            .param("keyword", title))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            JsonNode records = json.readTree(listBody).path("data").path("records");
            assertThat(records.size()).isEqualTo(1);
            assertThat(records.get(0).path("id").asLong()).isEqualTo(docId);
            assertThat(records.get(0).path("docType").asText()).isEqualTo("DISEASE");
        } finally {
            mvc.perform(delete("/api/admin/knowledge/documents/" + docId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
        }
    }
}
