package com.zhidao.observability;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 限流过滤器挂在正确的位置、按正确的口径计数。
 *
 * <p>用了一条独立的上下文（额度调到 2），并给每个用例伪造不同的 remoteAddr ——
 * 否则同一个 ChatLimiter 单例的三个用例会共享计数，谁先跑谁影响后面。
 */
@SpringBootTest(properties = {
        "zhidao.chat.limit.per-ip-per-minute=2",
        "zhidao.chat.limit.daily-quota=1000",
        "zhidao.chat.limit.max-concurrent=0"
})
@AutoConfigureMockMvc
class RateLimitFilterTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ChatMetrics metrics;

    /** 每个用例用自己的 IP，避免共享 limiter 计数 */
    private static RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private String body() throws Exception {
        return objectMapper.writeValueAsString(Map.of("text", "我头晕三天了"));
    }

    @Test
    @DisplayName("第 3 次请求被挡成 429，且带 Retry-After")
    void thirdRequestIsLimited() throws Exception {
        String ip = "10.9.9.1";
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/chat").with(from(ip))
                            .contentType(MediaType.APPLICATION_JSON).content(body()))
                    .andExpect(request().asyncStarted());
        }
        mockMvc.perform(post("/api/chat").with(from(ip))
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error").value("rate_limited"))
                .andExpect(jsonPath("$.reason").value("rate"));

        // 被挡回去的请求必须进指标，否则运维看到"成功率 100%"而用户全在被限流
        org.assertj.core.api.Assertions.assertThat(
                ((Number) ((java.util.Map<?, ?>) metrics.summary().get("chat")).get("limited")).longValue())
                .isGreaterThanOrEqualTo(1L);
    }

    @Test
    @DisplayName("GET /api/chat/health 不消耗对话额度")
    void healthIsNotCounted() throws Exception {
        String ip = "10.9.9.2";
        for (int i = 0; i < 6; i++) {
            mockMvc.perform(get("/api/chat/health").with(from(ip)))
                    .andExpect(status().isOk());
        }
        // 单 IP 额度只有 2，真被计数的话第 3 次就该 429 了
        mockMvc.perform(post("/api/chat").with(from(ip))
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(request().asyncStarted());
    }

    @Test
    @DisplayName("报告端点走自己的桶，不占对话额度")
    void reportUsesOwnBucket() throws Exception {
        String ip = "10.9.9.3";
        for (int i = 0; i < 4; i++) {
            // 这里只关心"没被对话限流拦截"，返回码本身由 ReportController 决定
            mockMvc.perform(post("/api/report/terms").with(from(ip))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of("text", "谷丙转氨酶偏高"))));
        }
        mockMvc.perform(post("/api/chat").with(from(ip))
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(request().asyncStarted());
    }

    @Test
    @DisplayName("被限流时的响应体沿用旧契约：error=rate_limited + reason")
    void limitedBodyShape() throws Exception {
        String ip = "10.9.9.5";
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/chat").with(from(ip))
                            .contentType(MediaType.APPLICATION_JSON).content(body()))
                    .andExpect(request().asyncStarted());
        }
        String json = mockMvc.perform(post("/api/chat").with(from(ip))
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isTooManyRequests())
                .andReturn().getResponse().getContentAsString();
        // 前端与运维脚本都按这两个字段判断"是限流，不是故障"
        org.assertj.core.api.Assertions.assertThat(json)
                .contains("rate_limited")
                .contains("retryAfterSec");
    }
}
