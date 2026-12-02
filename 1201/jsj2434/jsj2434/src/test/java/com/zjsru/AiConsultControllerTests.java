package com.zjsru;

import com.zjsru.controller.AiConsultController;
import com.zjsru.service.AiConsultService;
import com.zjsru.service.ChatTurn;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 控制器契约测试：页面模型、POST/GET 接口、参数校验、异常统一出口。用桩模型，不连百炼。 */
class AiConsultControllerTests {

    private static MockMvc mockMvcWith(ChatModel stub) {
        return MockMvcBuilders.standaloneSetup(new AiConsultController(new AiConsultService(stub))).build();
    }

    private static ChatModel stubAnswering(String answer) {
        return prompt -> new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
    }

    @Test
    void postAcceptsHistoryAndReturnsResultEnvelope() throws Exception {
        mockMvcWith(stubAnswering("建议就诊科室：神经内科"))
                .perform(post("/api/public/ai/consult")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"symptom":"没有咳嗽，但有点恶心",
                                 "history":[{"role":"user","content":"我最近头痛"},
                                            {"role":"assistant","content":"请问持续多久？"}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").value("建议就诊科室：神经内科"));
    }

    @Test
    void oldClientWithoutHistoryStillWorks() throws Exception {
        mockMvcWith(stubAnswering("stub"))
                .perform(post("/api/public/ai/consult")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symptom\":\"头痛\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    void blankSymptomReturnsResultFail() throws Exception {
        mockMvcWith(stubAnswering("stub"))
                .perform(post("/api/public/ai/consult")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symptom\":\"   \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.msg").value("症状描述不能为空"));
    }

    @Test
    void getDemoEndpointStaysSingleTurn() throws Exception {
        List<Message> captured = new ArrayList<>();
        ChatModel stub = prompt -> {
            captured.addAll(prompt.getInstructions());
            return new ChatResponse(List.of(new Generation(new AssistantMessage("stub"))));
        };
        mockMvcWith(stub)
                .perform(get("/api/public/ai/consult").param("symptom", "头痛"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        org.junit.jupiter.api.Assertions.assertEquals(2, captured.size());
    }

    @Test
    void modelFailureStillReturnsResultStructure() throws Exception {
        ChatModel broken = prompt -> {
            throw new IllegalStateException("boom");
        };
        mockMvcWith(broken)
                .perform(post("/api/public/ai/consult")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symptom\":\"头痛\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.msg", containsString("AI 服务调用失败")));
    }
}
