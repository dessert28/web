package com.zhidao.controller;

import com.zhidao.adapter.HospitalAdapterRegistry;
import com.zhidao.agent.LlmAgentAdapter;
import com.zhidao.agent.LlmConfigService;
import com.zhidao.observability.ChatLimiter;
import com.zhidao.observability.ChatMetrics;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 健康检查与运行指标。无需认证。
 *
 * <p>刻意返回<b>依赖状态</b>而不只是 {@code {"status":"UP"}}：
 * 答辩现场如果院区适配器没注册上、或者模型 Key 没生效，一个孤零零的 "UP"
 * 会让人以为一切正常。字段名沿用迁移前 BFF 的契约
 * （llmConfigured / llm / ocrModel / mode / quota），前端与脚本无需改。
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final HospitalAdapterRegistry adapters;
    private final LlmConfigService config;
    private final LlmAgentAdapter llm;
    private final ChatLimiter chatLimiter;
    private final ChatMetrics metrics;

    /*
     * 手写构造而不是 @RequiredArgsConstructor：有两个 ChatLimiter bean，
     * @Qualifier 写在字段上不会被 Lombok 复制到构造参数上（需要额外配
     * lombok.copyableAnnotations），结果就是启动时 NoUniqueBeanDefinitionException。
     */
    public HealthController(HospitalAdapterRegistry adapters, LlmConfigService config,
                            LlmAgentAdapter llm,
                            @Qualifier("chatLimiter") ChatLimiter chatLimiter,
                            ChatMetrics metrics) {
        this.adapters = adapters;
        this.config = config;
        this.llm = llm;
        this.chatLimiter = chatLimiter;
        this.metrics = metrics;
    }

    @GetMapping
    public Map<String, Object> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "UP");
        m.put("service", "zhidao-backend");
        m.put("time", LocalDateTime.now());

        boolean configured = config.isConfigured();
        m.put("llmConfigured", configured);
        // 与 llmConfigured 分开：配了 Key 但连续失败进入冷却时，这里会是 false，
        // 一眼就能看出"不是没配，是调不通"
        m.put("llmAvailable", llm.available());

        Map<String, Object> llmInfo = new LinkedHashMap<>();
        llmInfo.put("provider", config.provider());
        llmInfo.put("model", config.model());
        // 只回显地址，**永不回显 Key**
        llmInfo.put("baseURL", config.normalizedBaseUrl());
        m.put("llm", llmInfo);

        m.put("ocrModel", config.isVisionConfigured() ? config.visionModel() : null);
        m.put("mode", configured ? "llm" : "rule-routing");
        m.put("quota", chatLimiter.stats());
        m.put("hospitals", adapters.codes());
        // 边界声明：AI 编排就在本进程里，省得评委找错地方
        m.put("note", "AI 编排在 com.zhidao.agent（ChatOrchestrator + Supervisor/Triage/"
                + "Retrieval/Reviewer/Scheduler 五 Agent），对话入口见 POST /api/chat");
        return m;
    }

    /**
     * 运行指标 —— 对照旧 BFF 的 GET /api/health/metrics。
     *
     * <p>只给聚合值（成功率、P50/P95、限流次数、降级分布），
     * 不含任何用户文本 —— 所以它可以匿名可读。
     */
    @GetMapping("/metrics")
    public Map<String, Object> metrics() {
        Map<String, Object> m = new LinkedHashMap<>(metrics.summary());
        m.put("degrade", metrics.modes());
        m.put("quota", chatLimiter.stats());
        return m;
    }
}
