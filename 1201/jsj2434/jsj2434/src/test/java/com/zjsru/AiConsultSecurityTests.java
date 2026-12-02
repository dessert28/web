package com.zjsru;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 验证问诊页与接口对匿名开放：路径名里的 public 不会自动放行，必须显式写进 Security 配置。
 * 空症状用例在参数校验阶段就返回，不会真的调用百炼。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AiConsultSecurityTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void consultPageIsPublic() throws Exception {
        mockMvc.perform(get("/ai-consult"))
                .andExpect(status().isOk())
                .andExpect(view().name("ai-consult"))
                .andExpect(model().attribute("apiUrl", "/api/public/ai/consult"))
                .andExpect(model().attributeExists("pageTitle", "tip", "emptyTip"));
    }

    @Test
    void consultApiIsPublicAndCsrfIsDisabled() throws Exception {
        mockMvc.perform(post("/api/public/ai/consult")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symptom\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.msg").value("症状描述不能为空"));
    }
}
