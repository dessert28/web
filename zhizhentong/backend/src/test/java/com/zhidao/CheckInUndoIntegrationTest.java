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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 自助签到撤销接口测试。
 *
 * <p>锁住的回归：checkin_at 允许为 NULL，MyBatis-Plus 的 updateById
 * 默认忽略 null 字段 —— 撤销必须显式清空并刷新后仍为空。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CheckInUndoIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private String token;
    private long bookingId;

    @BeforeEach
    void setUp() throws Exception {
        String login = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"demo\",\"password\":\"demo1234\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        token = json.readTree(login).path("data").path("token").asText();

        String bookings = mvc.perform(get("/api/bookings").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        bookingId = -1;
        for (JsonNode o : json.readTree(bookings).path("data")) {
            String st = o.path("status").asText();
            if ("CREATED".equals(st) || "CONFIRMED".equals(st)) {
                bookingId = o.path("id").asLong();
                break;
            }
        }
        assertThat(bookingId).as("种子数据里 demo 应有未结束的预约单").isPositive();
    }

    private JsonNode detail() throws Exception {
        String body = mvc.perform(get("/api/bookings/{id}", bookingId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data");
    }

    @Test
    @DisplayName("签到后可以撤销，撤销后的签到时间重新查询确实为空")
    void checkInThenUndoClearsTimestamp() throws Exception {
        String checked = mvc.perform(post("/api/bookings/{id}/checkin", bookingId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(checked).path("data").path("checkinAt").asText()).isNotBlank();

        String undone = mvc.perform(delete("/api/bookings/{id}/checkin", bookingId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode undoneData = json.readTree(undone).path("data");
        assertThat(undoneData.hasNonNull("checkinAt")).isFalse();
        assertThat(detail().hasNonNull("checkinAt")).as("重新查询也必须为空").isFalse();

        // 幂等：再撤销一次仍然成功
        mvc.perform(delete("/api/bookings/{id}/checkin", bookingId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }
}
