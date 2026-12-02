package com.zjsru.sy3.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 动态模型配置服务（内存态运行时配置优先，环境变量兜底）。
 *
 * <p>安全边界：
 * <ul>
 *   <li>服务端不持久化 Key，仅存进程内存；</li>
 *   <li>绝不打印 Key 到日志，也绝不在任何 GET 接口回显 Key。</li>
 * </ul></p>
 */
@Service
public class LlmConfigService {

    private static final String PLACEHOLDER_KEY = "sk-local-placeholder";
    private static final Pattern URL_PATTERN = Pattern.compile("^https?://", Pattern.CASE_INSENSITIVE);

    private static final Map<String, String[]> PRESETS = Map.of(
            "anzhiyu", new String[]{"https://www.anzhiyu.com", "deepseek-v4.1-flash-1017"},
            "deepseek", new String[]{"https://api.deepseek.com", "deepseek-chat"},
            "openai", new String[]{"https://api.openai.com", "gpt-4o-mini"},
            "qwen", new String[]{"https://dashscope.aliyuncs.com/compatible-mode", "qwen-plus"},
            "moonshot", new String[]{"https://api.moonshot.cn", "moonshot-v1-8k"},
            "ollama", new String[]{"http://localhost:11434", "qwen2.5:7b"}
    );

    private static final class RuntimeConfig {
        final String apiKey;
        final String provider;
        final String baseURL;
        final String model;

        RuntimeConfig(String apiKey, String provider, String baseURL, String model) {
            this.apiKey = apiKey;
            this.provider = provider;
            this.baseURL = baseURL;
            this.model = model;
        }
    }

    private volatile RuntimeConfig runtime = null;

    @Value("${spring.ai.openai.api-key:}")
    private String envApiKey;

    @Value("${spring.ai.openai.base-url:https://www.anzhiyu.com}")
    private String envBaseUrl;

    @Value("${spring.ai.openai.chat.options.model:deepseek-v4.1-flash-1017}")
    private String envModel;

    private boolean isRealKey(String key) {
        return key != null && !key.isBlank() && !PLACEHOLDER_KEY.equals(key.trim());
    }

    public Optional<String> apiKey() {
        RuntimeConfig rt = this.runtime;
        if (rt != null && isRealKey(rt.apiKey)) {
            return Optional.of(rt.apiKey);
        }
        if (isRealKey(envApiKey)) {
            return Optional.of(envApiKey.trim());
        }
        return Optional.empty();
    }

    public boolean isConfigured() {
        return apiKey().isPresent();
    }

    public String source() {
        RuntimeConfig rt = this.runtime;
        if (rt != null && isRealKey(rt.apiKey)) {
            return "runtime";
        }
        if (isRealKey(envApiKey)) {
            return "env";
        }
        return "none";
    }

    public String provider() {
        RuntimeConfig rt = this.runtime;
        return rt != null ? rt.provider : (isRealKey(envApiKey) ? "env" : "anzhiyu");
    }

    public String baseUrl() {
        RuntimeConfig rt = this.runtime;
        if (rt != null && rt.baseURL != null && !rt.baseURL.isBlank()) {
            return rt.baseURL;
        }
        return envBaseUrl;
    }

    public String model() {
        RuntimeConfig rt = this.runtime;
        if (rt != null && rt.model != null && !rt.model.isBlank()) {
            return rt.model;
        }
        return envModel;
    }

    /**
     * 归一化网关地址：去掉尾部斜杠与尾部 /v1，避免 OpenAiApi 重复拼接 /v1/v1/...
     */
    public String normalizedBaseUrl() {
        String b = baseUrl() == null ? "" : baseUrl().trim();
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        if (b.endsWith("/v1")) {
            b = b.substring(0, b.length() - 3);
        }
        return b;
    }

    public boolean isValidBaseUrl(String baseURL) {
        return baseURL == null || baseURL.isBlank() || URL_PATTERN.matcher(baseURL.trim()).find();
    }

    public void setRuntime(String apiKey, String provider, String baseURL, String model) {
        String p = (provider == null || provider.isBlank()) ? "anzhiyu" : provider.trim().toLowerCase();
        String[] preset = PRESETS.getOrDefault(p, PRESETS.get("anzhiyu"));
        String resolvedBase = (baseURL == null || baseURL.isBlank()) ? preset[0] : baseURL.trim();
        String resolvedModel = (model == null || model.isBlank()) ? preset[1] : model.trim();
        this.runtime = new RuntimeConfig(apiKey.trim(), p, resolvedBase, resolvedModel);
    }

    public void clearRuntime() {
        this.runtime = null;
    }
}
