package com.zjsru.sy3;

import com.zjsru.sy3.service.LlmConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 动态模型配置页面与接口测试（参考 zhidao 模型设置）。
 */
@SpringBootTest(properties = "spring.ai.openai.api-key=sk-local-placeholder")
@AutoConfigureMockMvc
class LlmConfigTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LlmConfigService llmConfigService;

    @AfterEach
    void tearDown() {
        llmConfigService.clearRuntime();
    }

    @Test
    void anonymousCannotAccessAiSettingsWhenDemoModeOff() throws Exception {
        mockMvc.perform(get("/ai-settings"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(get("/api/llm-config"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(500));
    }

    @Test
    @WithMockUser(username = "patient", roles = "PATIENT")
    void authenticatedCanViewPageSaveNormalizeAndClearWithoutEchoingKey() throws Exception {
        mockMvc.perform(get("/ai-settings"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("AI 模型设置")));

        String secretKey = "sk-test-secret-never-echo";
        mockMvc.perform(post("/api/llm-config")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "deepseek",
                                  "baseURL": "https://api.deepseek.com/v1/",
                                  "model": "deepseek-chat",
                                  "apiKey": "%s"
                                }
                                """.formatted(secretKey)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.source").value("runtime"))
                .andExpect(jsonPath("$.data.model").value("deepseek-chat"))
                .andExpect(content().string(not(containsString(secretKey))));

        // 验证 /v1 与尾部斜杠被正确归一化
        assertEquals("https://api.deepseek.com", llmConfigService.normalizedBaseUrl());

        mockMvc.perform(get("/api/llm-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configured").value(true))
                .andExpect(jsonPath("$.data.source").value("runtime"))
                .andExpect(content().string(not(containsString(secretKey))));

        // 清除运行时配置
        mockMvc.perform(post("/api/llm-config")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"apiKey\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.source").value("none"))
                .andExpect(jsonPath("$.data.configured").value(false));
    }

    @Test
    @WithMockUser(username = "patient", roles = "PATIENT")
    void rejectsInvalidBaseUrlAndUnconfiguredTestProbe() throws Exception {
        mockMvc.perform(post("/api/llm-config")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "provider": "custom",
                                  "baseURL": "ftp://invalid-host",
                                  "model": "qwen-plus",
                                  "apiKey": "sk-abc"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.msg").value(containsString("http://")));

        mockMvc.perform(post("/api/llm-config/test")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.msg").value(containsString("API Key")));
    }
}
