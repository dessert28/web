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

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 用药计划 CRUD、HH:mm 校验、成员隔离与用药核对端点。
 */
@SpringBootTest
@AutoConfigureMockMvc
class MedicationPlanIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private String token;

    @BeforeEach
    void login() throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"demo\",\"password\":\"demo1234\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        token = json.readTree(body).path("data").path("token").asText();
    }

    private JsonNode postPlan(String memberHeader, Map<String, Object> payload, int expectStatus)
            throws Exception {
        var req = post("/api/patient/medications")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload));
        if (memberHeader != null) req = req.header("X-Member-Id", memberHeader);
        String body = mvc.perform(req)
                .andExpect(status().is(expectStatus))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body);
    }

    @Test
    @DisplayName("创建时 times 归一化为去重排序 HH:mm，可改可删")
    void crudAndNormalizeTimes() throws Exception {
        JsonNode created = postPlan(null, Map.of(
                "drugName", "二甲双胍", "dose", "0.5g", "times", "20:00, abc 08:00"), 400);
        assertThat(created.path("code").asInt()).isEqualTo(40001);

        JsonNode ok = postPlan(null, Map.of(
                "drugName", "二甲双胍", "dose", "0.5g", "times", "20:00, 08:00,08:00"), 200);
        JsonNode data = ok.path("data");
        long id = data.path("id").asLong();
        assertThat(data.path("times").asText()).isEqualTo("08:00,20:00");
        assertThat(data.path("enabled").asBoolean()).isTrue();

        String list = mvc.perform(get("/api/patient/medications")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(list).contains("\"id\":" + id);

        String updated = mvc.perform(put("/api/patient/medications/" + id)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "drugName", "二甲双胍缓释片", "times", "07:30", "enabled", false))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(updated).path("data").path("times").asText()).isEqualTo("07:30");
        assertThat(json.readTree(updated).path("data").path("enabled").asBoolean()).isFalse();

        mvc.perform(delete("/api/patient/medications/" + id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("非法时间、空时间、结束早于开始均返回 40001")
    void rejectInvalidTimesAndDates() throws Exception {
        JsonNode badTime = postPlan(null, Map.of(
                "drugName", "氨氯地平", "times", "25:00"), 400);
        assertThat(badTime.path("code").asInt()).isEqualTo(40001);

        JsonNode flatTime = postPlan(null, Map.of(
                "drugName", "氨氯地平", "times", "8点"), 400);
        assertThat(flatTime.path("code").asInt()).isEqualTo(40001);

        JsonNode badRange = postPlan(null, Map.of(
                "drugName", "氨氯地平", "times", "08:00",
                "startDate", "2026-12-20", "endDate", "2026-12-10"), 400);
        assertThat(badRange.path("code").asInt()).isEqualTo(40001);
    }

    @Test
    @DisplayName("用药计划按成员隔离，跨成员删除按不存在")
    void memberIsolation() throws Exception {
        String memberBody = mvc.perform(post("/api/patient/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "用药成员-" + System.nanoTime()))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long memberId = json.readTree(memberBody).path("data").path("id").asLong();
        String hdr = String.valueOf(memberId);
        try {
            JsonNode memberPlan = postPlan(hdr, Map.of(
                    "drugName", "成员用药", "times", "09:00"), 200);
            long id = memberPlan.path("data").path("id").asLong();

            String selfList = mvc.perform(get("/api/patient/medications")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(selfList).doesNotContain("\"id\":" + id + ",");

            String memberList = mvc.perform(get("/api/patient/medications")
                            .header("Authorization", "Bearer " + token)
                            .header("X-Member-Id", hdr))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(memberList).contains("\"id\":" + id);

            mvc.perform(delete("/api/patient/medications/" + id)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound());

            mvc.perform(delete("/api/patient/medications/" + id)
                            .header("Authorization", "Bearer " + token)
                            .header("X-Member-Id", hdr))
                    .andExpect(status().isOk());
        } finally {
            mvc.perform(delete("/api/patient/members/" + memberId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("用药核对端点：缺省读当前成员档案（青霉素过敏 + 头孢克肟给交叉告警）")
    void medicationCheckEndpoint() throws Exception {
        String body = mvc.perform(post("/api/patient/medication-check")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("candidate", "头孢克肟"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode data = json.readTree(body).path("data");
        assertThat(data.path("ok").asBoolean()).isTrue();
        assertThat(data.path("warnings").toString()).contains("allergy_cross");
        assertThat(data.path("warnings").toString()).doesNotContain("allergy_exact");
        assertThat(data.path("disclaimer").asText()).contains("不判断药物相互作用");
        assertThat(data.path("sources").isArray()).isTrue();
    }
}
