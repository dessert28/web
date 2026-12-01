package com.zjsru;

import com.zjsru.service.AiConsultService;
import com.zjsru.service.ChatTurn;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用桩 ChatModel 截获"真正发给模型的消息列表"。
 * 不调远端服务、不需要 API Key，就能验证多轮拼接的角色、顺序与截断。
 */
class AiConsultServiceTests {

    private record Capture(List<Message> messages, String answer) {
    }

    /** 桩模型：只记录 Prompt 里的消息，返回一句假答案。 */
    private record Stub(Capture capture) implements ChatModel {
        @Override
        public ChatResponse call(org.springframework.ai.chat.prompt.Prompt prompt) {
            capture.messages().addAll(prompt.getInstructions());
            return new ChatResponse(List.of(new Generation(new AssistantMessage(capture.answer()))));
        }
    }

    private static AiConsultService serviceWith(Capture capture) {
        return new AiConsultService(new Stub(capture));
    }

    private static List<ChatTurn> turns(int count) {
        List<ChatTurn> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(new ChatTurn(i % 2 == 0 ? "user" : "assistant", "历史第" + i + "条"));
        }
        return list;
    }

    @Test
    void firstTurnSendsSystemAndCurrentUserMessage() {
        Capture capture = new Capture(new ArrayList<>(), "stub answer");
        String answer = serviceWith(capture).consult("最近三天头痛、发烧38.5℃");

        assertEquals("stub answer", answer);
        assertEquals(2, capture.messages().size());
        assertInstanceOf(org.springframework.ai.chat.messages.SystemMessage.class, capture.messages().get(0));
        assertInstanceOf(UserMessage.class, capture.messages().get(1));
        assertEquals("最近三天头痛、发烧38.5℃", capture.messages().get(1).getText());
    }

    @Test
    void oneHistoryTurnKeepsRolesAndOrder() {
        Capture capture = new Capture(new ArrayList<>(), "stub answer");
        serviceWith(capture).consult("没有咳嗽，但有点恶心", List.of(
                new ChatTurn("user", "我最近头痛"),
                new ChatTurn("assistant", "请问头痛持续多久了？哪个部位？")));

        assertEquals(4, capture.messages().size());   // SYSTEM + USER + ASSISTANT + USER(本次)
        assertInstanceOf(UserMessage.class, capture.messages().get(1));
        assertInstanceOf(AssistantMessage.class, capture.messages().get(2));
        assertEquals("请问头痛持续多久了？哪个部位？", capture.messages().get(2).getText());
        assertEquals("没有咳嗽，但有点恶心", capture.messages().get(3).getText());
    }

    @Test
    void longHistoryIsTruncatedToLastTwelve() {
        Capture capture = new Capture(new ArrayList<>(), "stub answer");
        serviceWith(capture).consult("还有点恶心", turns(20));

        // SYSTEM + 最近 12 条历史 + 本次 USER = 14，而不是 22
        assertEquals(AiConsultService.MAX_HISTORY_MESSAGES + 2, capture.messages().size());
        assertEquals("历史第8条", capture.messages().get(1).getText());
        assertEquals("历史第19条", capture.messages().get(12).getText());
        assertEquals("还有点恶心", capture.messages().get(13).getText());
    }

    @Test
    void nullAndBlankHistoryEntriesAreIgnored() {
        Capture capture = new Capture(new ArrayList<>(), "stub answer");
        serviceWith(capture).consult("我头痛", java.util.Arrays.asList(
                null,
                new ChatTurn("user", "  "),
                new ChatTurn("assistant", "上次问过年龄"),
                new ChatTurn("weird", "其它角色按 user 处理")));

        assertEquals(4, capture.messages().size());
        assertEquals("上次问过年龄", capture.messages().get(1).getText());
        assertInstanceOf(AssistantMessage.class, capture.messages().get(1));
        assertInstanceOf(UserMessage.class, capture.messages().get(2));
    }

    @Test
    void nullHistoryFallsBackToSingleTurn() {
        Capture capture = new Capture(new ArrayList<>(), "stub answer");
        serviceWith(capture).consult("我头痛", null);
        assertEquals(2, capture.messages().size());
        assertTrue(capture.messages().get(1).getText().contains("头痛"));
    }
}
