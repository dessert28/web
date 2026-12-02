package com.zjsru.sy3.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 动态 ChatClient 工厂：每次按 LlmConfigService 当前生效的 Base URL、模型和 Key 构造客户端。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DynamicChatClientFactory {

    private final LlmConfigService config;

    public Optional<ChatClient> create() {
        return create(2);
    }

    public Optional<ChatClient> createForProbe() {
        return create(1);
    }

    private Optional<ChatClient> create(int maxAttempts) {
        Optional<String> key = config.apiKey();
        if (key.isEmpty()) {
            return Optional.empty();
        }
        try {
            OpenAiApi api = OpenAiApi.builder()
                    .baseUrl(config.normalizedBaseUrl())
                    .apiKey(key.get())
                    .build();
            OpenAiChatModel chatModel = OpenAiChatModel.builder()
                    .openAiApi(api)
                    .defaultOptions(OpenAiChatOptions.builder()
                            .model(config.model())
                            .build())
                    .retryTemplate(RetryTemplate.builder().maxAttempts(maxAttempts).build())
                    .build();
            return Optional.of(ChatClient.create(chatModel));
        } catch (Exception e) {
            log.warn("动态构造 ChatClient 失败 type={} msg={}", e.getClass().getSimpleName(), e.getMessage());
            return Optional.empty();
        }
    }
}
