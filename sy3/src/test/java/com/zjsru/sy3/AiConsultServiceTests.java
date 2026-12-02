package com.zjsru.sy3;

import com.zjsru.sy3.service.AiConsultService;
import com.zjsru.sy3.service.ChatTurn;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 桩 ChatModel 验证多轮消息组装（2 / 4 / 6 / 14 条截断与提示词规则）。
 */
class AiConsultServiceTests {

    private record Capture(List<Message> messages, String answer) {
    }

    private record StubChatModel(Capture capture) implements ChatModel {
        @Override
        public ChatResponse call(Prompt prompt) {
            capture.messages().addAll(prompt.getInstructions());
            return new ChatResponse(List.of(new Generation(new AssistantMessage(capture.answer()))));
        }
    }

    private static AiConsultService serviceWith(Capture capture) {
        return new AiConsultService(new StubChatModel(capture));
    }

    @Test
    void multiTurnSequenceCountsTwoFourSixMessagesInOrder() {
        // 第 1 轮：SYSTEM + USER = 2 条
        Capture c1 = new Capture(new ArrayList<>(), "建议就诊神经内科或发热门诊。本建议仅供参考，不能替代医生诊断。");
        serviceWith(c1).consult("最近三天头痛、发烧38.5℃，该看什么科", List.of());
        assertEquals(2, c1.messages().size());
        assertInstanceOf(SystemMessage.class, c1.messages().get(0));
        assertInstanceOf(UserMessage.class, c1.messages().get(1));
        assertTrue(c1.messages().get(0).getText().contains("不要再次重复免责声明"));

        // 第 2 轮：SYSTEM + U1 + A1 + U2 = 4 条
        Capture c2 = new Capture(new ArrayList<>(), "结合您前面提到的三天发热，建议查血常规与C反应蛋白。");
        serviceWith(c2).consult("那我需要做哪些检查", List.of(
                new ChatTurn("user", "最近三天头痛、发烧38.5℃，该看什么科"),
                new ChatTurn("assistant", c1.answer())
        ));
        assertEquals(4, c2.messages().size());
        assertInstanceOf(UserMessage.class, c2.messages().get(1));
        assertInstanceOf(AssistantMessage.class, c2.messages().get(2));
        assertEquals("那我需要做哪些检查", c2.messages().get(3).getText());

        // 第 3 轮：SYSTEM + U1 + A1 + U2 + A2 + U3 = 6 条
        Capture c3 = new Capture(new ArrayList<>(), "了解您对青霉素过敏，就诊时请主动告知医生以避开青霉素类药物。");
        serviceWith(c3).consult("我还对青霉素过敏，有影响吗", List.of(
                new ChatTurn("user", "最近三天头痛、发烧38.5℃，该看什么科"),
                new ChatTurn("assistant", c1.answer()),
                new ChatTurn("user", "那我需要做哪些检查"),
                new ChatTurn("assistant", c2.answer())
        ));
        assertEquals(6, c3.messages().size());
        assertEquals("我还对青霉素过敏，有影响吗", c3.messages().get(5).getText());
    }

    @Test
    void historyOverTwelveTurnsIsTruncatedToLatestTwelve() {
        List<ChatTurn> history = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            history.add(new ChatTurn(i % 2 == 0 ? "user" : "assistant", "历史第" + i + "条"));
        }
        Capture capture = new Capture(new ArrayList<>(), "ok");
        serviceWith(capture).consult("最新问题", history);

        assertEquals(AiConsultService.MAX_HISTORY_MESSAGES + 2, capture.messages().size());
        assertEquals("历史第8条", capture.messages().get(1).getText());
        assertEquals("历史第19条", capture.messages().get(12).getText());
        assertEquals("最新问题", capture.messages().get(13).getText());
    }

    @Test
    void nullAndBlankTurnsAreFilteredOut() {
        Capture capture = new Capture(new ArrayList<>(), "ok");
        serviceWith(capture).consult("头痛", Arrays.asList(
                null,
                new ChatTurn("user", "   "),
                new ChatTurn("assistant", "上一轮回答")
        ));
        assertEquals(3, capture.messages().size());
        assertInstanceOf(AssistantMessage.class, capture.messages().get(1));
        assertEquals("头痛", capture.messages().get(2).getText());
    }
}
