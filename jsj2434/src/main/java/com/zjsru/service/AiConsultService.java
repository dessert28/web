package com.zjsru.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能预问诊：单轮入口保留课堂演示，多轮入口把前端回传的历史还原成消息列表。
 *
 * <p>模型本身无状态；所谓多轮，就是每轮把历史问答连同本次提问重新发给模型。
 * system 单独传，历史按时间正序放进 messages，本次提问必须在最后。</p>
 */
@Service
public class AiConsultService {

    /** 与前端保持一致的历史条数上限，防止上下文过长导致变慢、费用上升。 */
    public static final int MAX_HISTORY_MESSAGES = 12;

    /**
     * 系统提示词：身份、追问策略与医疗边界。
     * 「最多追问 3 轮」必须写，否则模型会无限追问，患者永远拿不到结论。
     */
    private static final String SYSTEM_PROMPT = """
            你是医院智能预问诊助手，采用"先追问、后建议"策略：
            1. 首轮不要给科室建议，先针对患者描述挑出最关键的 1-2 个缺失信息提问
               （年龄、持续时间、具体部位、伴随症状、有无基础病等）。
            2. 每次只问 1-2 个问题，简短中文，不要一次列一大串。
            3. 结合上文，不要重复询问已经回答过的信息；追问最多 3 轮，信息够了就给 1-3 个科室 + 就医前注意事项。
            4. 出现胸痛、呼吸困难、意识不清、大出血等急症信号，立即提示急诊，停止追问。
            5. 不确诊、不开药、不给剂量；回答简洁分录，末尾附：本建议仅供参考，不能替代医生诊断。
            """;

    private final ChatClient chatClient;

    public AiConsultService(ChatModel chatModel) {
        this.chatClient = ChatClient.create(chatModel);
    }

    /** 单轮入口：保留原有调用方式，GET 演示接口与旧客户端继续可用。 */
    public String consult(String symptom) {
        return consult(symptom, List.of());
    }

    /**
     * 多轮入口。
     *
     * @param symptom 本次患者输入
     * @param history 之前轮次的原文问答，可为 null
     */
    public String consult(String symptom, List<ChatTurn> history) {
        List<Message> messages = new ArrayList<>();
        if (history != null && !history.isEmpty()) {
            int from = Math.max(0, history.size() - MAX_HISTORY_MESSAGES);
            for (ChatTurn turn : history.subList(from, history.size())) {
                if (turn == null || turn.content() == null || turn.content().isBlank()) {
                    continue;
                }
                messages.add("assistant".equalsIgnoreCase(turn.role())
                        ? new AssistantMessage(turn.content())
                        : new UserMessage(turn.content()));
            }
        }
        messages.add(new UserMessage(symptom));

        return chatClient.prompt()
                .system(SYSTEM_PROMPT)
                .messages(messages)
                .call()
                .content();
    }
}
