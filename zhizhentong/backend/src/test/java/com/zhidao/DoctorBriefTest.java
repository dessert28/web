package com.zhidao;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.entity.ChatMessage;
import com.zhidao.entity.DoctorBriefToken;
import com.zhidao.mapper.ChatMessageMapper;
import com.zhidao.mapper.DoctorBriefTokenMapper;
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
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 医生端一次性预问诊摘要全流程测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
class DoctorBriefTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private DoctorBriefTokenMapper tokenMapper;

    @Autowired
    private ChatMessageMapper chatMessageMapper;

    @Autowired
    private com.zhidao.mapper.AccessAuditMapper auditMapper;

    private String patientToken;

    @BeforeEach
    void login() throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"demo\",\"password\":\"demo1234\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        patientToken = json.readTree(body).path("data").path("token").asText();
        assertThat(patientToken).isNotBlank();
    }

    @Test
    @DisplayName("兼容端点 brief-shares：签发含 id -> 列表 -> 撤销后状态与撤销时间可见")
    void briefSharesCompatibilityEndpoint() throws Exception {
        String issueBody = mvc.perform(post("/api/patient/brief-shares")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode issueData = json.readTree(issueBody).path("data");
        long shareId = issueData.path("id").asLong();
        String rawToken = issueData.path("token").asText();
        assertThat(shareId).isPositive();
        assertThat(rawToken).isNotBlank();
        assertThat(issueData.path("sharePath").asText()).isEqualTo("/doctor/brief?token=" + rawToken);
        assertThat(issueData.path("expiresAt").asText()).isNotBlank();

        String listBody = mvc.perform(get("/api/patient/brief-shares")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode found = null;
        for (JsonNode item : json.readTree(listBody).path("data")) {
            if (item.path("id").asLong() == shareId) {
                found = item;
                break;
            }
        }
        assertThat(found).isNotNull();
        assertThat(found.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(found.path("expiresAt").asText()).isNotBlank();
        assertThat(found.path("createdAt").asText()).isNotBlank();

        mvc.perform(delete("/api/patient/brief-shares/" + shareId)
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk());

        mvc.perform(get("/api/doctor/brief/" + rawToken))
                .andExpect(status().isGone());

        String afterList = mvc.perform(get("/api/patient/brief-shares")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode revokedItem = null;
        for (JsonNode item : json.readTree(afterList).path("data")) {
            if (item.path("id").asLong() == shareId) {
                revokedItem = item;
                break;
            }
        }
        assertThat(revokedItem).isNotNull();
        assertThat(revokedItem.path("status").asText()).isEqualTo("REVOKED");
        assertThat(revokedItem.path("revokedAt").asText()).isNotBlank();
    }

    @Test
    @DisplayName("签发分享令牌需要患者登录：未登录返回 401")
    void issueTokenRequiresAuth() throws Exception {
        MvcResult r = mvc.perform(post("/api/patient/brief-token"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(body).path("code").asInt()).isEqualTo(40100);
    }

    @Test
    @DisplayName("签发 -> 首次调阅 200（无 null 字段、含免责声明）-> 二次调阅 410（41001）")
    void issueAndConsumeOnce() throws Exception {
        MvcResult issueRes = mvc.perform(post("/api/patient/brief-token")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn();

        String issueBody = issueRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode issueData = json.readTree(issueBody).path("data");
        String rawToken = issueData.path("token").asText();
        String sharePath = issueData.path("sharePath").asText();
        String expiresAt = issueData.path("expiresAt").asText();

        assertThat(rawToken).isNotBlank();
        assertThat(expiresAt).isNotBlank();
        assertThat(sharePath).isEqualTo("/doctor/brief?token=" + rawToken);

        // 首次匿名查阅：成功返回 200，字段完整无 null
        MvcResult firstGet = mvc.perform(get("/api/doctor/brief/" + rawToken))
                .andExpect(status().isOk())
                .andReturn();

        String briefBody = firstGet.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode data = json.readTree(briefBody).path("data");
        assertThat(data.hasNonNull("chiefComplaint")).isTrue();
        assertThat(data.hasNonNull("presentIllness")).isTrue();
        assertThat(data.path("allergies").isArray()).isTrue();
        assertThat(data.path("medications").isArray()).isTrue();
        assertThat(data.path("chronicDiseases").isArray()).isTrue();
        assertThat(data.path("completedExams").isArray()).isTrue();
        assertThat(data.path("suggestions").isArray()).isTrue();
        assertThat(data.path("generatedAt").asText()).isNotBlank();

        // 种子患者档案里的脱敏列表与免责声明
        assertThat(data.path("allergies")).extracting(JsonNode::asText).contains("青霉素");
        assertThat(data.path("medications")).extracting(JsonNode::asText).contains("二甲双胍");
        assertThat(data.path("chronicDiseases")).extracting(JsonNode::asText).contains("高血压");
        assertThat(data.path("completedExams").size()).isGreaterThan(0);
        assertThat(data.path("suggestions"))
                .extracting(JsonNode::asText)
                .contains("本摘要由患者授权生成，仅作就诊参考，不构成医疗诊断");

        // 库中只存 SHA-256 哈希，不存原始 token
        Long rawMatches = tokenMapper.selectCount(new LambdaQueryWrapper<DoctorBriefToken>()
                .eq(DoctorBriefToken::getTokenHash, rawToken));
        assertThat(rawMatches).isZero();

        // 二次查阅（即使带上患者 JWT 也必须作废）：返回 HTTP 410 + 41002（已使用）
        MvcResult secondGet = mvc.perform(get("/api/doctor/brief/" + rawToken)
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isGone())
                .andReturn();

        String secondBody = secondGet.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(secondBody).path("code").asInt()).isEqualTo(41002);
        JsonNode secondData = json.readTree(secondBody).path("data");
        assertThat(secondData.isMissingNode() || secondData.isNull()).isTrue();
    }

    @Test
    @DisplayName("无效 token 返回 404（40401），带上患者 JWT 同样返回 404")
    void invalidTokenReturns404IgnoringJwt() throws Exception {
        MvcResult anon = mvc.perform(get("/api/doctor/brief/nonexistent-token-xyz"))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(json.readTree(anon.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40401);

        MvcResult withJwt = mvc.perform(get("/api/doctor/brief/nonexistent-token-xyz")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(json.readTree(withJwt.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40401);
    }

    @Test
    @DisplayName("新患者无病历时空字段给空串/空数组；含敏感信息的对话在摘要中脱敏")
    void emptyFieldsAreNeverNullAndChatsAreMasked() throws Exception {
        String phone = "139" + String.format("%08d", System.nanoTime() % 100_000_000L);
        String regBody = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试患者\",\"phone\":\"" + phone + "\",\"password\":\"Pass123456\",\"agreed\":true}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode regData = json.readTree(regBody).path("data");
        String newJwt = regData.path("token").asText();
        long newUserId = regData.path("userId").asLong();

        ChatMessage msg = new ChatMessage();
        msg.setUserId(newUserId);
        msg.setSessionId("s-brief-" + System.nanoTime());
        msg.setTurnId("t-brief-1");
        msg.setRole(ChatMessage.ROLE_USER);
        msg.setContent("咽痛发热两天，联系电话 13800138000");
        chatMessageMapper.insert(msg);

        String issueBody = mvc.perform(post("/api/patient/brief-token")
                        .header("Authorization", "Bearer " + newJwt))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String rawToken = json.readTree(issueBody).path("data").path("token").asText();

        String briefBody = mvc.perform(get("/api/doctor/brief/" + rawToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode data = json.readTree(briefBody).path("data");
        assertThat(data.path("chiefComplaint").asText())
                .contains("咽痛发热")
                .doesNotContain("13800138000");
        assertThat(data.path("presentIllness").asText())
                .contains("咽痛发热")
                .doesNotContain("13800138000");
        assertThat(data.path("allergies").isArray()).isTrue();
        assertThat(data.path("allergies")).isEmpty();
        assertThat(data.path("medications").isArray()).isTrue();
        assertThat(data.path("medications")).isEmpty();
        assertThat(data.path("chronicDiseases").isArray()).isTrue();
        assertThat(data.path("chronicDiseases")).isEmpty();
        assertThat(data.path("completedExams").isArray()).isTrue();
        assertThat(data.path("completedExams")).isEmpty();
        assertThat(data.path("suggestions"))
                .extracting(JsonNode::asText)
                .containsExactly("本摘要由患者授权生成，仅作就诊参考，不构成医疗诊断");
    }

    @Test
    @DisplayName("有效令牌列表只返回未使用/未撤销/未过期；撤销后调阅返回 410（41001）")
    void listAndRevokeTokens() throws Exception {
        String issueBody = mvc.perform(post("/api/patient/brief-token")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String rawToken = json.readTree(issueBody).path("data").path("token").asText();

        String listBody = mvc.perform(get("/api/patient/brief-tokens")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode list = json.readTree(listBody).path("data");
        assertThat(list.size()).isGreaterThanOrEqualTo(1);
        long tokenId = list.get(0).path("id").asLong();

        // 撤销后，未使用令牌被消费返回 410/41001
        mvc.perform(delete("/api/patient/brief-tokens/" + tokenId)
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk());
        MvcResult revoked = mvc.perform(get("/api/doctor/brief/" + rawToken))
                .andExpect(status().isGone())
                .andReturn();
        assertThat(json.readTree(revoked.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(41001);

        // 撤销后不再出现在有效列表
        String afterList = mvc.perform(get("/api/patient/brief-tokens")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(afterList).path("data").toString()).doesNotContain("\"id\":" + tokenId + ",");

        // 无效 token 写 BRIEF_VIEW_INVALID 审计
        mvc.perform(get("/api/doctor/brief/no-such-token"))
                .andExpect(status().isNotFound());
        assertThat(auditMapper.selectCount(new LambdaQueryWrapper<com.zhidao.entity.AccessAudit>()
                .eq(com.zhidao.entity.AccessAudit::getAction,
                        com.zhidao.entity.AccessAudit.ACTION_BRIEF_VIEW_INVALID))).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("已过期令牌返回 410（41001）")
    void expiredTokenReturns410() throws Exception {
        String issueBody = mvc.perform(post("/api/patient/brief-token")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String rawToken = json.readTree(issueBody).path("data").path("token").asText();

        // 将最新一条记录的 expiresAt 改为过去时间
        DoctorBriefToken latest = tokenMapper.selectOne(new LambdaQueryWrapper<DoctorBriefToken>()
                .orderByDesc(DoctorBriefToken::getId)
                .last("LIMIT 1"));
        latest.setExpiresAt(LocalDateTime.now().minusMinutes(5));
        tokenMapper.updateById(latest);

        MvcResult res = mvc.perform(get("/api/doctor/brief/" + rawToken))
                .andExpect(status().isGone())
                .andReturn();
        assertThat(json.readTree(res.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(41001);
    }
}
