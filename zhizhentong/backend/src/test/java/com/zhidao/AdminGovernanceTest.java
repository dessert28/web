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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 管理端治理与公共内容切片集成测试。
 *
 * <p>覆盖：角色权限、药品维护与统计、周报发布流转、公开周报匿名可见性，
 * 以及未登录 401 / 患者 403 的权限边界。测试数据全部自建并在 finally 清理，
 * 不依赖种子数据的固定 id。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminGovernanceTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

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

    private JsonNode bodyOf(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String uniqueLetters(String prefix, int length) {
        long v = System.nanoTime();
        StringBuilder sb = new StringBuilder(prefix);
        for (int i = 0; i < length; i++) {
            sb.append((char) ('A' + (int) Math.floorMod(v, 26L)));
            v /= 26;
        }
        return sb.toString();
    }

    private String uniqueTag() {
        return Long.toString(System.nanoTime(), 36).toUpperCase();
    }

    /* ============================ 权限边界 ============================ */

    @Test
    @DisplayName("未登录访问治理接口返回 401，患者访问返回 403")
    void permissionBoundaries() throws Exception {
        String[] getPaths = {
                "/api/admin/roles",
                "/api/admin/medicines",
                "/api/admin/weekly-reports",
                "/api/admin/stats/medicines"
        };
        for (String path : getPaths) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            MvcResult forbidden = mvc.perform(get(path)
                            .header("Authorization", "Bearer " + patientToken))
                    .andExpect(status().isForbidden())
                    .andReturn();
            assertThat(bodyOf(forbidden).path("code").asInt()).isEqualTo(40300);
        }

        mvc.perform(post("/api/admin/roles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"TEST_ROLE\",\"name\":\"测试\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/admin/medicines")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"测试药品\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/admin/weekly-reports/1")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        // 公开周报列表匿名可访问
        mvc.perform(get("/api/weekly-reports")).andExpect(status().isOk());
    }

    /* ============================ 角色权限 ============================ */

    @Test
    @DisplayName("ADMIN 角色分页/创建/更新/删除自定义角色，内置 PATIENT 禁止删除")
    void roleCrudAndBuiltinProtection() throws Exception {
        String code = uniqueLetters("T_ROLE_", 6);
        String otherCode = uniqueLetters("T_OTHER_", 6);
        Long roleId = null;
        Long builtinPatientId = null;

        try {
            // 从列表中定位内置 PATIENT 角色，不依赖固定 id
            String listResp = mvc.perform(get("/api/admin/roles")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("keyword", "PATIENT")
                            .param("page", "1")
                            .param("size", "50"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            JsonNode records = json.readTree(listResp).path("data").path("records");
            for (JsonNode r : records) {
                if ("PATIENT".equals(r.path("code").asText())) {
                    builtinPatientId = r.path("id").asLong();
                }
            }
            assertThat(builtinPatientId).isNotNull();

            // 创建自定义角色
            String createBody = json.writeValueAsString(Map.of(
                    "code", code,
                    "name", "测试角色",
                    "description", "初始描述",
                    "permissions", "test:read,test:write",
                    "enabled", true
            ));
            MvcResult created = mvc.perform(post("/api/admin/roles")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andExpect(status().isOk())
                    .andReturn();
            roleId = bodyOf(created).path("data").path("id").asLong();
            assertThat(roleId).isPositive();

            // 关键词分页命中
            MvcResult filtered = mvc.perform(get("/api/admin/roles")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("keyword", code))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode filteredData = bodyOf(filtered).path("data");
            assertThat(filteredData.path("total").asLong()).isEqualTo(1L);
            assertThat(filteredData.path("records").get(0).path("code").asText()).isEqualTo(code);
            assertThat(filteredData.path("records").get(0).path("permissions").asText())
                    .isEqualTo("test:read,test:write");

            // 重复编码返回 409 / 40900
            MvcResult duplicate = mvc.perform(post("/api/admin/roles")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andExpect(status().isConflict())
                    .andReturn();
            assertThat(bodyOf(duplicate).path("code").asInt()).isEqualTo(40900);

            // 更新：编码不可改（传入不同 code 应被忽略），其余字段生效
            String updateBody = json.writeValueAsString(Map.of(
                    "code", otherCode,
                    "name", "测试角色改名",
                    "description", "更新后的描述",
                    "permissions", "test:read",
                    "enabled", false
            ));
            mvc.perform(put("/api/admin/roles/" + roleId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isOk());

            MvcResult afterUpdate = mvc.perform(get("/api/admin/roles")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("keyword", code))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode updated = bodyOf(afterUpdate).path("data").path("records").get(0);
            assertThat(updated.path("id").asLong()).isEqualTo(roleId);
            assertThat(updated.path("code").asText()).isEqualTo(code);
            assertThat(updated.path("name").asText()).isEqualTo("测试角色改名");
            assertThat(updated.path("description").asText()).isEqualTo("更新后的描述");
            assertThat(updated.path("permissions").asText()).isEqualTo("test:read");
            assertThat(updated.path("enabled").asBoolean()).isFalse();

            // 内置角色禁止删除
            MvcResult builtinDelete = mvc.perform(delete("/api/admin/roles/" + builtinPatientId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isBadRequest())
                    .andReturn();
            assertThat(bodyOf(builtinDelete).path("code").asInt()).isEqualTo(40000);

            // 删除自定义角色
            mvc.perform(delete("/api/admin/roles/" + roleId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            roleId = null;

            MvcResult afterDelete = mvc.perform(get("/api/admin/roles")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("keyword", code))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(bodyOf(afterDelete).path("data").path("total").asLong()).isZero();

            // 不存在返回 40400
            MvcResult missingUpdate = mvc.perform(put("/api/admin/roles/999999")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isNotFound())
                    .andReturn();
            assertThat(bodyOf(missingUpdate).path("code").asInt()).isEqualTo(40400);

            MvcResult missingDelete = mvc.perform(delete("/api/admin/roles/999999")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNotFound())
                    .andReturn();
            assertThat(bodyOf(missingDelete).path("code").asInt()).isEqualTo(40400);
        } finally {
            if (roleId != null) {
                mvc.perform(delete("/api/admin/roles/" + roleId)
                        .header("Authorization", "Bearer " + adminToken));
            }
        }
    }

    /* ============================ 药品与统计 ============================ */

    @Test
    @DisplayName("药品多条件分页/创建/更新/删除，统计按院区聚合")
    void medicineCrudFiltersAndStats() throws Exception {
        String hospitalCode = "T-GOV-M-" + uniqueTag();
        String tag = uniqueTag();
        List<Long> createdIds = new ArrayList<>();
        try {
            // 负库存校验
            mvc.perform(post("/api/admin/medicines")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "name", "非法药品" + tag,
                                    "stock", -1,
                                    "price", 1,
                                    "usageCount", 0
                            ))))
                    .andExpect(status().isBadRequest());

            String nameA = "测试降糖药A-" + tag;
            String nameB = "测试降压药B-" + tag;
            String nameC = "测试降糖药C-" + tag;

            long idA = createMedicine(hospitalCode, nameA, "降糖药", "0.5g*30片",
                    10, new BigDecimal("12.50"), 50);
            createdIds.add(idA);
            long idB = createMedicine(hospitalCode, nameB, "降压药", "5mg*14片",
                    20, new BigDecimal("8.00"), 30);
            createdIds.add(idB);
            long idC = createMedicine(hospitalCode, nameC, "降糖药", "0.25g*24粒",
                    5, new BigDecimal("3.25"), 70);
            createdIds.add(idC);

            // 多条件分页
            MvcResult byCategory = mvc.perform(get("/api/admin/medicines")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("hospitalCode", hospitalCode)
                            .param("category", "降糖药")
                            .param("page", "1")
                            .param("size", "20"))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(bodyOf(byCategory).path("data").path("total").asLong()).isEqualTo(2L);

            MvcResult byKeyword = mvc.perform(get("/api/admin/medicines")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("hospitalCode", hospitalCode)
                            .param("keyword", nameA))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(bodyOf(byKeyword).path("data").path("total").asLong()).isEqualTo(1L);
            assertThat(bodyOf(byKeyword).path("data").path("records").get(0).path("id").asLong())
                    .isEqualTo(idA);

            // 更新
            String updateBody = json.writeValueAsString(Map.of(
                    "hospitalCode", hospitalCode,
                    "name", nameA + "-改",
                    "category", "降糖药",
                    "spec", "0.5g*60片",
                    "stock", 11,
                    "price", new BigDecimal("13.00"),
                    "usageCount", 55,
                    "enabled", false
            ));
            mvc.perform(put("/api/admin/medicines/" + idA)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isOk());

            MvcResult updated = mvc.perform(get("/api/admin/medicines")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("hospitalCode", hospitalCode)
                            .param("keyword", nameA))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode updatedRow = bodyOf(updated).path("data").path("records").get(0);
            assertThat(updatedRow.path("stock").asInt()).isEqualTo(11);
            assertThat(updatedRow.path("usageCount").asInt()).isEqualTo(55);
            assertThat(updatedRow.path("enabled").asBoolean()).isFalse();
            assertThat(updatedRow.path("name").asText()).isEqualTo(nameA + "-改");

            // 删除 B 后列表不可见，再次删除 404
            mvc.perform(delete("/api/admin/medicines/" + idB)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            createdIds.remove(idB);

            MvcResult afterDelete = mvc.perform(get("/api/admin/medicines")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("hospitalCode", hospitalCode)
                            .param("keyword", nameB))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(bodyOf(afterDelete).path("data").path("total").asLong()).isZero();

            mvc.perform(delete("/api/admin/medicines/" + idB)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNotFound());

            // 统计：A(11,55) + C(5,70) = 库存 16 / 使用 125；降糖药 125，降压药已删
            MvcResult statsResp = mvc.perform(get("/api/admin/stats/medicines")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("hospitalCode", hospitalCode))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode stats = bodyOf(statsResp).path("data");
            assertThat(stats.path("totalKinds").asLong()).isEqualTo(2L);
            assertThat(stats.path("totalStock").asLong()).isEqualTo(16L);
            assertThat(stats.path("totalUsage").asLong()).isEqualTo(125L);

            JsonNode topUsed = stats.path("topUsed");
            assertThat(topUsed.size()).isEqualTo(2);
            assertThat(topUsed.get(0).path("name").asText()).isEqualTo(nameC);
            assertThat(topUsed.get(0).path("usageCount").asLong()).isEqualTo(70L);
            assertThat(topUsed.get(1).path("name").asText()).isEqualTo(nameA + "-改");
            assertThat(topUsed.get(1).path("usageCount").asLong()).isEqualTo(55L);

            JsonNode categories = stats.path("categories");
            assertThat(categories.size()).isEqualTo(1);
            assertThat(categories.get(0).path("name").asText()).isEqualTo("降糖药");
            assertThat(categories.get(0).path("value").asLong()).isEqualTo(125L);
        } finally {
            for (Long id : createdIds) {
                mvc.perform(delete("/api/admin/medicines/" + id)
                        .header("Authorization", "Bearer " + adminToken));
            }
        }
    }

    private long createMedicine(String hospitalCode, String name, String category, String spec,
                                int stock, BigDecimal price, int usageCount) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("hospitalCode", hospitalCode);
        body.put("name", name);
        body.put("category", category);
        body.put("spec", spec);
        body.put("stock", stock);
        body.put("price", price);
        body.put("usageCount", usageCount);
        body.put("enabled", true);
        MvcResult created = mvc.perform(post("/api/admin/medicines")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return bodyOf(created).path("data").path("id").asLong();
    }

    /* ============================ 周报 ============================ */

    @Test
    @DisplayName("周报日期校验、多条件分页、发布后匿名可见且草稿/已提交不可见")
    void weeklyReportValidationFiltersAndPublish() throws Exception {
        String hospitalCode = "T-GOV-W-" + uniqueTag();
        String tag = uniqueTag();
        List<Long> createdIds = new ArrayList<>();
        Long draftId = null;
        Long submittedId = null;
        Long publishedId = null;

        try {
            // 结束日期早于开始日期 → 400 / 40000
            MvcResult badWeek = mvc.perform(post("/api/admin/weekly-reports")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "hospitalCode", hospitalCode,
                                    "title", "非法周期周报-" + tag,
                                    "weekStart", "2026-01-11",
                                    "weekEnd", "2026-01-05",
                                    "content", "周期非法",
                                    "submitter", "测试员",
                                    "status", "DRAFT"
                            ))))
                    .andExpect(status().isBadRequest())
                    .andReturn();
            assertThat(bodyOf(badWeek).path("code").asInt()).isEqualTo(40000);

            // 非法状态 → 400
            mvc.perform(post("/api/admin/weekly-reports")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "hospitalCode", hospitalCode,
                                    "title", "非法状态周报-" + tag,
                                    "weekStart", "2026-01-05",
                                    "weekEnd", "2026-01-11",
                                    "content", "状态非法",
                                    "status", "ARCHIVED"
                            ))))
                    .andExpect(status().isBadRequest());

            draftId = createWeeklyReport(hospitalCode, "草稿周报-" + tag, "2026-01-05",
                    "2026-01-11", "草稿正文-" + tag, "DRAFT");
            createdIds.add(draftId);
            submittedId = createWeeklyReport(hospitalCode, "已提交周报-" + tag, "2026-01-05",
                    "2026-01-11", "已提交正文-" + tag, "SUBMITTED");
            createdIds.add(submittedId);
            publishedId = createWeeklyReport(hospitalCode, "已发布周报-" + tag, "2026-01-12",
                    "2026-01-18", "已发布正文-" + tag, "PUBLISHED");
            createdIds.add(publishedId);

            // 管理端多条件分页
            MvcResult draftPage = mvc.perform(get("/api/admin/weekly-reports")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("hospitalCode", hospitalCode)
                            .param("status", "DRAFT")
                            .param("keyword", tag))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(bodyOf(draftPage).path("data").path("total").asLong()).isEqualTo(1L);
            assertThat(bodyOf(draftPage).path("data").path("records").get(0).path("id").asLong())
                    .isEqualTo(draftId);

            MvcResult allPage = mvc.perform(get("/api/admin/weekly-reports")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("hospitalCode", hospitalCode)
                            .param("keyword", tag))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(bodyOf(allPage).path("data").path("total").asLong()).isEqualTo(3L);

            // 匿名公开列表：只有 PUBLISHED
            MvcResult publicBefore = mvc.perform(get("/api/weekly-reports")
                            .param("hospitalCode", hospitalCode))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode beforeRecords = bodyOf(publicBefore).path("data");
            assertThat(beforeRecords.size()).isEqualTo(1);
            assertThat(beforeRecords.get(0).path("id").asLong()).isEqualTo(publishedId);
            assertThat(beforeRecords.get(0).path("content").asText()).isEqualTo("已发布正文-" + tag);

            // PUT status=PUBLISHED 发布草稿
            String publishBody = json.writeValueAsString(Map.of(
                    "hospitalCode", hospitalCode,
                    "title", "草稿周报-" + tag,
                    "weekStart", "2026-01-05",
                    "weekEnd", "2026-01-11",
                    "content", "草稿正文-" + tag,
                    "submitter", "测试员",
                    "status", "PUBLISHED"
            ));
            mvc.perform(put("/api/admin/weekly-reports/" + draftId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(publishBody))
                    .andExpect(status().isOk());

            MvcResult publicAfter = mvc.perform(get("/api/weekly-reports")
                            .param("hospitalCode", hospitalCode))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode afterRecords = bodyOf(publicAfter).path("data");
            List<Long> visibleIds = new ArrayList<>();
            for (JsonNode r : afterRecords) {
                visibleIds.add(r.path("id").asLong());
            }
            assertThat(visibleIds).containsExactlyInAnyOrder(publishedId, draftId);
            assertThat(visibleIds).doesNotContain(submittedId);

            // limit 生效
            MvcResult limited = mvc.perform(get("/api/weekly-reports")
                            .param("hospitalCode", hospitalCode)
                            .param("limit", "1"))
                    .andExpect(status().isOk())
                    .andReturn();
            assertThat(bodyOf(limited).path("data").size()).isEqualTo(1);

            // 已提交仍不可见
            MvcResult publicSubmitted = mvc.perform(get("/api/weekly-reports")
                            .param("hospitalCode", hospitalCode))
                    .andExpect(status().isOk())
                    .andReturn();
            for (JsonNode r : bodyOf(publicSubmitted).path("data")) {
                assertThat(r.path("id").asLong()).isNotEqualTo(submittedId);
                assertThat(r.path("status").asText()).isEqualTo("PUBLISHED");
            }
        } finally {
            for (Long id : createdIds) {
                mvc.perform(delete("/api/admin/weekly-reports/" + id)
                        .header("Authorization", "Bearer " + adminToken));
            }
        }
    }

    private long createWeeklyReport(String hospitalCode, String title, String weekStart,
                                    String weekEnd, String content, String status) throws Exception {
        MvcResult created = mvc.perform(post("/api/admin/weekly-reports")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "hospitalCode", hospitalCode,
                                "title", title,
                                "weekStart", weekStart,
                                "weekEnd", weekEnd,
                                "content", content,
                                "submitter", "测试员",
                                "status", status
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return bodyOf(created).path("data").path("id").asLong();
    }
}
