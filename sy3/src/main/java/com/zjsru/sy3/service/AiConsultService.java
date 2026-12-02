package com.zjsru.sy3.service;

import com.zjsru.sy3.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能预问诊服务：单轮与多轮入口。
 *
 * <p>模型无状态，每轮由调用方回传历史序列（最多保留最近 12 条）。
 * 首轮给出分诊建议与免责声明；第二轮起先承接新信息再回答当前问题，不重复科室建议与免责声明。</p>
 */
@Slf4j
@Service
public class AiConsultService {

    public static final int MAX_HISTORY_MESSAGES = 12;

    static final String SYSTEM_PROMPT = """
            你是医院智能预问诊助手，服务于“智能预问诊与门诊预约挂号”系统：
            1. 出现胸痛、呼吸困难、意识不清、大出血等急症信号时，立即提示前往急诊科或拨打120。
            2. 首轮对话（历史为空）：结合患者描述给出 1-3 个推荐挂号科室及简明就医前注意事项；若有关键信息缺失可顺带提醒补充，并在首轮回答末尾附一句：本建议仅供参考，不能替代医生诊断。
            3. 第二轮及后续对话（已有历史）：必须先简短承接患者前文已提到的症状与新补充的信息（例如“结合您前面提到的……”），再直接回答当前问题；不要重复已经说过的内容，不要每轮重发完整分诊报告或原样重发前一轮的科室建议，也不要再次重复免责声明。
            4. 全程使用简短清晰的中文，不确诊、不开药、不给具体药物剂量。
            """;

    private final ChatClient fixedChatClient;
    private final DynamicChatClientFactory clientFactory;

    @Autowired
    public AiConsultService(DynamicChatClientFactory clientFactory) {
        this.fixedChatClient = null;
        this.clientFactory = clientFactory;
    }

    /** 供离线单元测试传入桩 ChatModel 使用。 */
    public AiConsultService(ChatModel chatModel) {
        this.fixedChatClient = ChatClient.create(chatModel);
        this.clientFactory = null;
    }

    public String consult(String symptom) {
        return consult(symptom, List.of());
    }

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

        // 含 1 条 system + messages.size() 条对话，满足 2 / 4 / 6... 的消息序列验收核对
        int totalSequenceSize = 1 + messages.size();
        log.info("AI 预问诊拼装完成 historyCount={} totalSequenceSize={}", messages.size() - 1, totalSequenceSize);

        ChatClient client = resolveClient();
        return client.prompt()
                .system(SYSTEM_PROMPT)
                .messages(messages)
                .call()
                .content();
    }

    private ChatClient resolveClient() {
        if (fixedChatClient != null) {
            return fixedChatClient;
        }
        return clientFactory.create()
                .orElseThrow(() -> new BusinessException("尚未配置 AI 模型 API Key，请先前往「模型设置」页面填写并保存"));
    }
}
