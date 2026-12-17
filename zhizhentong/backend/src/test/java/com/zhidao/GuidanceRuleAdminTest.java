package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.ReviewerAgent;
import com.zhidao.agent.TriageAgent;
import com.zhidao.agent.contract.TriagePayload;
import com.zhidao.agent.rules.RedFlagRule;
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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 导诊规则管理端配置 + 运行时热更新集成测试。
 *
 * <p>覆盖：权限 401/403、默认规则已初始化、新增/修改/删除规则 CRUD、
 * 正则语法校验与同类型编码查重，以及新增红线/分诊/安全规则后
 * RedFlagRule / TriageAgent / ReviewerAgent 立即生效、删除后立即失效。
 * 测试自建规则并在 finally 中清理，避免污染其他用例。
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("导诊规则配置：管理端 CRUD 与运行时热更新")
class GuidanceRuleAdminTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private RedFlagRule redFlagRule;

    @Autowired
    private TriageAgent triageAgent;

    @Autowired
    private ReviewerAgent reviewerAgent;

    private String adminToken;
    private String patientToken;

    @BeforeEach
    void login() throws Exception {
        adminToken = loginAs("admin", "demo1234");
        patientToken = loginAs("demo", "demo1234");
    }

    private String loginAs(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("token").asText();
    }

    private JsonNode bodyOf(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private Map<String, Object> ruleBody(String type, String code, String name, String pattern,
                                         String content, String departments, String action,
                                         String replacement, boolean enabled) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("ruleType", type);
        map.put("code", code);
        map.put("name", name);
        map.put("pattern", pattern);
        map.put("content", content);
        map.put("departments", departments);
        map.put("action", action);
        map.put("replacement", replacement);
        map.put("enabled", enabled);
        map.put("sortOrder", 500);
        return map;
    }

    private long createRule(Map<String, Object> body) throws Exception {
        MvcResult r = mvc.perform(post("/api/admin/guidance-rules")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        long id = bodyOf(r).path("data").path("id").asLong();
        assertThat(id).isPositive();
        return id;
    }

    private void deleteRule(long id) throws Exception {
        mvc.perform(delete("/api/admin/guidance-rules/" + id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("权限边界：未登录 401，患者 403，管理员可看到默认规则")
    void permissionAndDefaults() throws Exception {
        mvc.perform(get("/api/admin/guidance-rules"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/guidance-rules")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        MvcResult r = mvc.perform(get("/api/admin/guidance-rules?size=100")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode page = bodyOf(r).path("data");
        assertThat(page.path("total").asLong()).isGreaterThanOrEqualTo(23);
        boolean hasRedFlag = false;
        for (JsonNode item : page.path("records")) {
            if ("RED_FLAG".equals(item.path("ruleType").asText())) {
                hasRedFlag = true;
            }
        }
        assertThat(hasRedFlag).isTrue();
    }

    @Test
    @DisplayName("急症红线新增后立即短路，停用/删除后立即失效；非法正则 400、重复编码 409")
    void redFlagRuleHotReload() throws Exception {
        String code = "TEST_RED_" + System.currentTimeMillis();
        String keyword = "测试鼻血关键词" + System.currentTimeMillis();
        long id = createRule(ruleBody("RED_FLAG", code, "测试红线",
                keyword, "请立即就医测试指引", null, null, null, true));
        try {
            RedFlagRule.RedFlagResult hit = redFlagRule.check("突然出现" + keyword);
            assertThat(hit.hit()).isNotNull();
            assertThat(hit.hit().getType()).isEqualTo(code.toUpperCase());
            assertThat(hit.hit().getGuidance()).contains("请立即就医测试指引");

            // 停用后立即不再命中
            mvc.perform(put("/api/admin/guidance-rules/" + id)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(ruleBody("RED_FLAG", code, "测试红线",
                                    keyword, "请立即就医测试指引", null, null, null, false))))
                    .andExpect(status().isOk());
            assertThat(redFlagRule.check("突然出现" + keyword).hit()).isNull();
        } finally {
            // 若已停用也允许删除
            deleteRule(id);
        }

        // 正则不合法
        MvcResult bad = mvc.perform(post("/api/admin/guidance-rules")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(ruleBody("RED_FLAG", "TEST_BAD_REGEX",
                                "坏正则", "(", "指引", null, null, null, true))))
                .andExpect(status().isBadRequest())
                .andReturn();
        assertThat(bodyOf(bad).path("code").asInt()).isEqualTo(40000);

        // 同类型编码重复
        String dupCode = "TEST_DUP_" + System.currentTimeMillis();
        long dupId = createRule(ruleBody("RED_FLAG", dupCode, "重复测试",
                "独特重复测试词", "指引", null, null, null, true));
        try {
            mvc.perform(post("/api/admin/guidance-rules")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(ruleBody("RED_FLAG", dupCode,
                                    "重复测试2", "另一条正则", "指引", null, null, null, true))))
                    .andExpect(status().isConflict());
        } finally {
            deleteRule(dupId);
        }
    }

    @Test
    @DisplayName("新增安全审查规则后 Reviewer 立即拦截，删除后恢复")
    void safetyRuleHotReload() throws Exception {
        String keyword = "绝对禁用测试词" + System.currentTimeMillis();
        long id = createRule(ruleBody("SAFETY", "TEST_SAFETY", "测试安全规则",
                keyword, "命中测试安全规则", null, "blocked", null, true));
        try {
            ReviewerAgent.SafetyResult blocked = reviewerAgent.applySafetyRules("答案中出现" + keyword);
            assertThat(blocked.blocked()).isTrue();
        } finally {
            deleteRule(id);
        }
        assertThat(reviewerAgent.applySafetyRules("答案中出现" + keyword).blocked()).isFalse();
    }

    @Test
    @DisplayName("新增分诊科室规则后 TriageAgent 立即推荐该科室，删除后不再推荐")
    void departmentRuleHotReload() throws Exception {
        String keyword = "测试分诊症状" + System.currentTimeMillis();
        long id = createRule(ruleBody("DEPARTMENT", "TEST_DEPT", "测试分诊规则",
                keyword, "测试推荐理由", "测试科A,测试科B", null, null, true));
        try {
            List<TriagePayload.Department> depts =
                    triageAgent.guessDepartments(Map.of(), "最近出现" + keyword);
            assertThat(depts).extracting(TriagePayload.Department::getName)
                    .contains("测试科A", "测试科B");
            assertThat(depts.get(0).getReason()).contains("测试推荐理由");
        } finally {
            deleteRule(id);
        }
        List<TriagePayload.Department> after =
                triageAgent.guessDepartments(Map.of(), "最近出现" + keyword);
        assertThat(after).extracting(TriagePayload.Department::getName)
                .doesNotContain("测试科A", "测试科B");
    }
}
