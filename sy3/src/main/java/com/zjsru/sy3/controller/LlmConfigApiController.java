package com.zjsru.sy3.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zjsru.sy3.domain.Result;
import com.zjsru.sy3.exception.BusinessException;
import com.zjsru.sy3.service.DynamicChatClientFactory;
import com.zjsru.sy3.service.LlmConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * AI 模型动态配置 REST 接口（统一返回 Result，绝不回显或打印 API Key）。
 */
@Slf4j
@RestController
@RequestMapping("/api/llm-config")
@RequiredArgsConstructor
public class LlmConfigApiController {

    private final LlmConfigService config;
    private final DynamicChatClientFactory clientFactory;
    private final ObjectMapper objectMapper;

    public record LlmConfigSaveRequest(String provider, String baseURL, String model, String apiKey) {
    }

    @GetMapping
    public Result<Map<String, Object>> getConfig() {
        return Result.success(buildStatusMap());
    }

    @PostMapping
    public Result<Map<String, Object>> saveConfig(@RequestBody(required = false) LlmConfigSaveRequest request) {
        if (request == null) {
            throw new BusinessException("请求体不能为空");
        }
        String apiKey = request.apiKey() == null ? "" : request.apiKey().trim();
        if (apiKey.isEmpty()) {
            config.clearRuntime();
            return Result.success("已清除运行时配置", buildStatusMap());
        }
        String baseURL = request.baseURL() == null ? "" : request.baseURL().trim();
        if (!config.isValidBaseUrl(baseURL)) {
            throw new BusinessException("接口地址必须以 http:// 或 https:// 开头");
        }
        config.setRuntime(apiKey, request.provider(), baseURL, request.model());
        log.info("已更新运行时 AI 模型配置 provider={} model={}", config.provider(), config.model());
        return Result.success("模型配置已保存", buildStatusMap());
    }

    @GetMapping("/models")
    public Result<Map<String, Object>> listModels() {
        if (!config.isConfigured()) {
            return Result.fail("请先填写 API Key 并保存，再获取模型列表");
        }
        String url = config.normalizedBaseUrl() + "/v1/models";
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(5000);
            factory.setReadTimeout(10000);
            String body = RestClient.builder().requestFactory(factory).build()
                    .get().uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + config.apiKey().orElse(""))
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(body == null || body.isBlank() ? "{}" : body);
            List<String> models = new ArrayList<>();
            for (JsonNode node : root.path("data")) {
                String id = node.path("id").asText("");
                if (!id.isBlank()) {
                    models.add(id);
                }
            }
            if (models.isEmpty()) {
                return Result.fail("该服务商未返回任何模型，请手动填写模型名称");
            }
            models.sort(Comparator.naturalOrder());
            return Result.success(Map.of(
                    "models", models,
                    "current", config.model()
            ));
        } catch (HttpStatusCodeException e) {
            int status = e.getStatusCode().value();
            log.warn("拉取模型列表失败 status={}", status);
            if (status == 401 || status == 403) {
                return Result.fail("API Key 无效或没有权限");
            }
            if (status == 404) {
                return Result.fail("该服务商未提供 /models 接口，请手动填写模型名");
            }
            return Result.fail("接口返回 HTTP " + status + "，请检查 Base URL");
        } catch (Exception e) {
            log.warn("拉取模型列表异常 type={}", e.getClass().getSimpleName());
            return Result.fail("连不上接口地址，请检查网络或 Base URL");
        }
    }

    @PostMapping("/test")
    public Result<Map<String, Object>> testConnection() {
        if (!config.isConfigured()) {
            return Result.fail("请先填写 API Key 并保存");
        }
        Optional<ChatClient> client = clientFactory.createForProbe();
        if (client.isEmpty()) {
            return Result.fail("客户端构造失败，请检查 Base URL");
        }
        long started = System.currentTimeMillis();
        try {
            String reply = client.get().prompt()
                    .system("你是连通性探针，只需简短回复“收到”。")
                    .user("请回复：收到")
                    .call()
                    .content();
            long cost = System.currentTimeMillis() - started;
            if (reply == null || reply.isBlank()) {
                return Result.fail("模型已响应但返回内容为空（耗时 " + cost + "ms），请确认模型名称是否正确");
            }
            return Result.success(
                    "连接正常，模型 " + config.model() + " 响应耗时 " + cost + "ms",
                    Map.of("latencyMs", cost, "model", config.model())
            );
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - started;
            String rawMsg = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
            log.warn("AI 模型连接测试失败 type={} latencyMs={}", e.getClass().getSimpleName(), cost);
            if (rawMsg.contains("401") || rawMsg.contains("403")
                    || rawMsg.contains("unauthorized") || rawMsg.contains("invalid api key")
                    || rawMsg.contains("authentication")) {
                return Result.fail("API Key 无效或没有权限");
            }
            if (rawMsg.contains("model") && (rawMsg.contains("not allowed") || rawMsg.contains("not found") || rawMsg.contains("404"))) {
                return Result.fail("当前模型名不可用或无权调用：" + config.model());
            }
            return Result.fail("连不上模型服务，请检查网络或 Base URL");
        }
    }

    private Map<String, Object> buildStatusMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configured", config.isConfigured());
        out.put("source", config.source());
        out.put("provider", config.provider());
        out.put("baseURL", config.baseUrl());
        out.put("model", config.model());
        return out;
    }
}
