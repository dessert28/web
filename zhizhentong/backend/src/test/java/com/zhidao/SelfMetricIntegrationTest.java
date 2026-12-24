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
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 患者自测指标：录入、列表、删除、校验与成员隔离。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SelfMetricIntegrationTest {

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

    private JsonNode postMetric(String header, Map<String, Object> payload, int expectStatus) throws Exception {
        var req = post("/api/patient/metrics")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload));
        if (header != null) req = req.header("X-Member-Id", header);
        String body = mvc.perform(req)
                .andExpect(status().is(expectStatus))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body);
    }

    private long createMember(String name) throws Exception {
        String body = mvc.perform(post("/api/patient/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", name))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data").path("id").asLong();
    }

    @Test
    @DisplayName("血压 120/80 默认单位 mmHg，列表可见，可删除")
    void createListDelete() throws Exception {
        JsonNode created = postMetric(null, Map.of(
                "metricType", "BP", "value1", 120, "value2", 80,
                "measuredAt", LocalDate.now().toString(), "note", "晨起"), 200);
        JsonNode data = created.path("data");
        long id = data.path("id").asLong();
        assertThat(data.path("unit").asText()).isEqualTo("mmHg");
        assertThat(data.path("metricType").asText()).isEqualTo("BP");

        String list = mvc.perform(get("/api/patient/metrics")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(list).contains("\"id\":" + id);

        mvc.perform(delete("/api/patient/metrics/" + id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("默认单位按类型补齐（血糖/体重/体温）")
    void defaultUnits() throws Exception {
        JsonNode glucose = postMetric(null, Map.of(
                "metricType", "GLUCOSE", "value1", 6.8,
                "measuredAt", LocalDate.now().toString()), 200);
        JsonNode weight = postMetric(null, Map.of(
                "metricType", "WEIGHT", "value1", 70,
                "measuredAt", LocalDate.now().toString()), 200);
        JsonNode temp = postMetric(null, Map.of(
                "metricType", "TEMP", "value1", 36.8,
                "measuredAt", LocalDate.now().toString()), 200);
        assertThat(glucose.path("data").path("unit").asText()).isEqualTo("mmol/L");
        assertThat(weight.path("data").path("unit").asText()).isEqualTo("kg");
        assertThat(temp.path("data").path("unit").asText()).isEqualTo("℃");
        for (JsonNode r : new JsonNode[]{glucose, weight, temp}) {
            mvc.perform(delete("/api/patient/metrics/" + r.path("data").path("id").asLong())
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("血压 80/120 与未来日期返回 40001/400")
    void rejectInvalidBloodPressureAndFutureDate() throws Exception {
        JsonNode badBp = postMetric(null, Map.of(
                "metricType", "BP", "value1", 80, "value2", 120,
                "measuredAt", LocalDate.now().toString()), 400);
        assertThat(badBp.path("code").asInt()).isEqualTo(40001);

        JsonNode noDiastolic = postMetric(null, Map.of(
                "metricType", "BP", "value1", 120,
                "measuredAt", LocalDate.now().toString()), 400);
        assertThat(noDiastolic.path("code").asInt()).isEqualTo(40001);

        JsonNode future = postMetric(null, Map.of(
                "metricType", "GLUCOSE", "value1", 5.6,
                "measuredAt", LocalDate.now().plusDays(1).toString()), 400);
        assertThat(future.path("code").asInt()).isEqualTo(40001);

        JsonNode badType = postMetric(null, Map.of(
                "metricType", "HEIGHT", "value1", 170,
                "measuredAt", LocalDate.now().toString()), 400);
        assertThat(badType.path("code").asInt()).isEqualTo(40001);
    }

    @Test
    @DisplayName("自测记录按成员隔离，跨成员删除返回 404")
    void memberIsolation() throws Exception {
        long memberId = createMember("自测成员-" + System.nanoTime());
        String hdr = String.valueOf(memberId);
        try {
            JsonNode memberMetric = postMetric(hdr, Map.of(
                    "metricType", "BP", "value1", 130, "value2", 85,
                    "measuredAt", LocalDate.now().toString(), "note", "成员血压"), 200);
            long id = memberMetric.path("data").path("id").asLong();

            String selfList = mvc.perform(get("/api/patient/metrics")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(selfList).doesNotContain("\"id\":" + id + ",");

            String memberList = mvc.perform(get("/api/patient/metrics")
                            .header("Authorization", "Bearer " + token)
                            .header("X-Member-Id", hdr))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(memberList).contains("\"id\":" + id);

            // 跨成员删除按不存在处理
            mvc.perform(delete("/api/patient/metrics/" + id)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNotFound());

            mvc.perform(delete("/api/patient/metrics/" + id)
                            .header("Authorization", "Bearer " + token)
                            .header("X-Member-Id", hdr))
                    .andExpect(status().isOk());
        } finally {
            mvc.perform(delete("/api/patient/members/" + memberId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        }
    }
}
