package com.zhidao.controller;

import com.zhidao.agent.LlmConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 健康检查的可见性与字段契约。
 *
 * <p>这些字段是答辩现场的第一诊断入口：{@code llmConfigured} 说"有没有 Key"，
 * {@code llmAvailable} 说"配了但现在调得通吗"，{@code mode} 说"这轮走的是模型还是规则"。
 * 三个混成一个 UP 就等于没有。
 */
@SpringBootTest
@AutoConfigureMockMvc
class HealthEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LlmConfigService config;

    @AfterEach
    void clearRuntime() {
        // setRuntime 是进程级状态，不清掉会污染同上下文的其他测试
        config.clearRuntime();
    }

    @Test
    @DisplayName("无 Key：mode=rule-routing，且不谎报识图可用")
    void noKey() throws Exception {
        config.clearRuntime();
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.llmConfigured").value(false))
                .andExpect(jsonPath("$.mode").value("rule-routing"))
                // 未配视觉模型时字段直接不出现（Jackson non_null），
                // 不能返回一个看起来像"配了"的空字符串
                .andExpect(jsonPath("$.ocrModel").doesNotExist());
    }

    @Test
    @DisplayName("配了 Key：mode=llm，模型名与地址如实回显")
    void withKey() throws Exception {
        config.setRuntime("sk-test-key", "deepseek", "https://api.deepseek.com", "deepseek-flash");
        mockMvc.perform(get("/api/health"))
                .andExpect(jsonPath("$.llmConfigured").value(true))
                .andExpect(jsonPath("$.mode").value("llm"))
                .andExpect(jsonPath("$.llm.model").value("deepseek-flash"))
                .andExpect(jsonPath("$.llm.baseURL").value("https://api.deepseek.com"));
    }

    @Test
    @DisplayName("绝不回显 Key")
    void neverEchoesKey() throws Exception {
        config.setRuntime("sk-super-secret-value", "deepseek", "https://api.deepseek.com", "deepseek-chat");
        String body = mockMvc.perform(get("/api/health"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("sk-super-secret-value");
    }

    @Test
    @DisplayName("quota 四个键齐全（答辩时能直接看出还剩多少额度）")
    void quotaShape() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(jsonPath("$.quota.inflight").exists())
                .andExpect(jsonPath("$.quota.usedToday").exists())
                .andExpect(jsonPath("$.quota.dailyQuota").value(500))
                .andExpect(jsonPath("$.quota.perIpPerMinute").value(20));
    }

    @Test
    @DisplayName("note 不再指向已删除的 frontend/server 目录")
    void noteIsNotStale() throws Exception {
        String body = mockMvc.perform(get("/api/health"))
                .andReturn().getResponse().getContentAsString();
        // 演进守卫：BFF 已在 6366e2a 删除，文案回潮会误导评委去找不存在的目录
        assertThat(body).doesNotContain("frontend/server");
        assertThat(body).contains("ChatOrchestrator");
    }

    @Test
    @DisplayName("GET /api/health/metrics 匿名可读，只有聚合值")
    void metricsIsPublic() throws Exception {
        mockMvc.perform(get("/api/health/metrics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.window.size").exists())
                // 空窗口时 successRate/p50 是 null，会被 non_null 序列化剥掉 —— 那正是"还没数据"
                .andExpect(jsonPath("$.chat.ok").exists())
                .andExpect(jsonPath("$.chat.limited").exists())
                .andExpect(jsonPath("$.chat.latencyMs").exists())
                .andExpect(jsonPath("$.quota.inflight").exists());
    }
}
