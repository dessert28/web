package com.zhidao.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.ChatOrchestrator;
import com.zhidao.agent.ChatRequest;
import com.zhidao.agent.RedactionService;
import com.zhidao.agent.contract.AgentEvent;
import com.zhidao.entity.ChatMessage;
import com.zhidao.observability.ChatLimiter;
import com.zhidao.observability.ChatMetrics;
import com.zhidao.observability.RateLimitFilter;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.ChatService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AI 导诊对话端点 —— 替代 Node BFF 的 POST /api/chat。
 *
 * <p>事件帧格式与 TypeScript 版 sse.ts 完全一致：
 * <pre>
 *   event: &lt;type&gt;\n
 *   data: &lt;json&gt;\n\n
 * </pre>
 * 前端的 14 种事件渲染器无需改动，只改请求指向。
 *
 * <p>输入校验对齐 chat.ts：空白文本 400、超 2000 字 413。
 *
 * <p>本轮还负责三件"旁路"的事，它们都不该拖慢回答：
 * <ol>
 *   <li><b>限流租约</b>：filter 里申请的名额必须挂到 SSE 的生命周期上，
 *       不能在 filter 的 finally 里释放（那时流还没结束，并发上限会形同虚设）
 *   <li><b>指标埋点</b>：成功率/时延/降级分布
 *   <li><b>对话留痕</b>：本轮问答落库，否则用户一刷新聊天记录就空了
 * </ol>
 */
@Slf4j
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final int MAX_TEXT_LENGTH = 2000;
    private static final long SSE_TIMEOUT_MS = 120_000L;

    private final ChatOrchestrator orchestrator;
    private final ObjectMapper objectMapper;
    private final ChatService chatService;
    private final RedactionService redaction;
    private final ChatMetrics metrics;
    private final ExecutorService executor = Executors.newCachedThreadPool();

    public ChatController(ChatOrchestrator orchestrator, ObjectMapper objectMapper,
                          ChatService chatService, RedactionService redaction, ChatMetrics metrics) {
        this.orchestrator = orchestrator;
        this.objectMapper = objectMapper;
        this.chatService = chatService;
        this.redaction = redaction;
        this.metrics = metrics;
    }

    /** 输入校验结果 */
    private record Validation(String error, String message, int status) {}

    /*
     * 不声明 produces = text/event-stream：校验失败要返回 JSON（400/413），
     * 一旦声明了 produces，Spring 会拿 text/event-stream 去序列化错误 JSON，
     * 找不到转换器就变成 500（实测踩过）。SSE 的 Content-Type 在成功路径上
     * 由 SseEmitter 自己设置。
     */
    @PostMapping
    public Object chat(@RequestBody(required = false) ChatRequest req, HttpServletRequest httpRequest) {
        Validation v = validate(req);
        if (v != null) {
            /*
             * 校验失败直接把请求打回去，不接管租约 ——
             * filter 的 finally 看到 attribute 还在，会自己释放这次名额。
             */
            return ResponseEntity.status(v.status())
                    .body(Map.of("error", v.error(), "message", v.message()));
        }

        /*
         * 身份与 IP 必须在**请求线程**里取。
         * SecurityContextHolder 默认是 ThreadLocal，进了下面的 executor 就什么都读不到了 ——
         * 症状是"登录用户聊完刷新，历史还是空的"，而日志里一点错都没有。
         */
        Optional<Long> userId = CurrentUser.optionalId();

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        attachLease(emitter, httpRequest);

        executor.submit(() -> {
            long started = System.currentTimeMillis();
            List<AgentEvent> events = List.of();
            StringBuilder assistant = new StringBuilder();
            try {
                ChatOrchestrator.TurnResult result = orchestrator.run(req);
                events = result.events();
                for (AgentEvent event : result.events()) {
                    // 顺手收正文：落库要用，与旧版 emitAndCollect 的 tokens[] 同构
                    if ("token".equals(event.getType()) && event.getText() != null) {
                        assistant.append(event.getText());
                    }
                    String json = objectMapper.writeValueAsString(event);
                    emitter.send(SseEmitter.event().name(event.getType()).data(json));
                }
                emitter.complete();
                metrics.record(ChatMetrics.OUTCOME_OK, System.currentTimeMillis() - started, modeOf(events));
            } catch (IOException e) {
                // 客户端断开是正常情况（用户关页面），不算服务端错误
                log.debug("[chat] SSE 连接已关闭: {}", e.getMessage());
                emitter.completeWithError(e);
                metrics.record(ChatMetrics.OUTCOME_FAILED, System.currentTimeMillis() - started, modeOf(events));
            } catch (Exception e) {
                log.error("[chat] 编排失败", e);
                metrics.record(ChatMetrics.OUTCOME_FAILED, System.currentTimeMillis() - started, modeOf(events));
                try {
                    AgentEvent caveat = AgentEvent.caveat("本轮回答未能完成，请稍后重试或转人工咨询。");
                    emitter.send(SseEmitter.event().name("caveat")
                            .data(objectMapper.writeValueAsString(caveat)));
                    emitter.complete();
                } catch (IOException ignored) {
                    emitter.completeWithError(e);
                }
            } finally {
                // 异常路径也要留痕：用户看到的和库里存的必须是同一轮对话
                persistTurn(userId, req, events, assistant.toString());
            }
        });
        return emitter;
    }

    /**
     * 把限流名额挂到 SSE 的生命周期上。
     *
     * <p>三个回调缺一不可：正常结束走 onCompletion，超时走 onTimeout，
     * 客户端断开或推送报错走 onError。漏一个的症状是"并发数只增不减，
     * 几分钟后所有人都被挡"——而服务本身看起来一切正常。
     */
    private void attachLease(SseEmitter emitter, HttpServletRequest request) {
        Object attr = request.getAttribute(RateLimitFilter.LEASE_ATTR);
        if (!(attr instanceof ChatLimiter.Lease lease)) {
            return;
        }
        // 取走 attribute：告诉 filter 的 finally「这个名额已经交给我了，别再释放」
        request.removeAttribute(RateLimitFilter.LEASE_ATTR);
        emitter.onCompletion(lease::close);
        emitter.onTimeout(() -> {
            lease.close();
            emitter.complete();
        });
        emitter.onError(e -> lease.close());
    }

    /**
     * 本轮问答落库。
     *
     * <p>三个"不写"的分支都是有意的：
     * <ul>
     *   <li>未登录 —— 导诊是匿名可用的，没有 userId 就没法归属，宁可不写也不伪造 demo 账号
     *   <li>没有 sessionId —— 前端没带会话键，写了也没法还原成一段对话
     *   <li>助手正文为空 —— 红线短路等场景只该留用户那句话，凭空多一条空气泡更糟
     * </ul>
     */
    private void persistTurn(Optional<Long> userId, ChatRequest req,
                             List<AgentEvent> events, String assistantText) {
        try {
            if (userId.isEmpty()) {
                metrics.bump("history.skipped_anonymous");
                return;
            }
            String sessionId = req == null ? null : req.getSessionId();
            if (sessionId == null || sessionId.isBlank()) {
                metrics.bump("history.skipped_no_session");
                return;
            }
            /*
             * turnId 以 done 事件为准：请求里的可能为 null，
             * 编排器会用 UUID 兜底。两条消息的配对键一旦不一致，
             * 前端还原对话时就会整体错行（用户的问和助手的答对不上）。
             */
            String turnId = events.stream()
                    .filter(e -> "done".equals(e.getType()))
                    .map(AgentEvent::getTurnId)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(req.getTurnId());

            // 出关口再脱敏一次：库里的纪律是「只存脱敏文本」，不能只信前端
            String userText = redaction.redact(nz(req.getText())).text();
            String botText = redaction.redact(nz(assistantText)).text();

            chatService.append(userId.get(), sessionId, turnId, ChatMessage.ROLE_USER, userText);
            chatService.append(userId.get(), sessionId, turnId, ChatMessage.ROLE_ASSISTANT, botText);
            metrics.bump("history.saved");
        } catch (Exception e) {
            // 留痕失败不能连累已经发出去的对话
            log.warn("[chat] 对话留痕失败: {}", e.getMessage());
        }
    }

    /** 本轮是模型答的还是规则兜底的 —— 从 done.degraded 读，别自己猜 */
    private static String modeOf(List<AgentEvent> events) {
        for (AgentEvent e : events) {
            if ("done".equals(e.getType()) && Boolean.TRUE.equals(e.getDegraded())) {
                return "rule";
            }
        }
        return "llm";
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /**
     * 事件 → SSE 帧文本 —— 对照 sse.ts 的 frame()：{@code event: <type>\ndata: <json>\n\n}。
     * 抽成独立方法便于单测（MockMvc 测异步 SseEmitter 的时序不可靠）。
     */
    public String toSseFrame(AgentEvent event) throws IOException {
        return "event: " + event.getType() + "\ndata: "
                + objectMapper.writeValueAsString(event) + "\n\n";
    }

    /** 健康检查：前端探测端点是否可用 */
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true, "engine", "spring-ai-java");
    }

    private Validation validate(ChatRequest req) {
        if (req == null || req.getText() == null || req.getText().trim().isEmpty()) {
            return new Validation("text_required", "请输入内容", 400);
        }
        if (req.getText().length() > MAX_TEXT_LENGTH) {
            return new Validation("text_too_long",
                    "输入太长（" + req.getText().length() + " 字，上限 " + MAX_TEXT_LENGTH
                            + " 字）。请简短描述症状，或把完整病历上传到「我的病历」。", 413);
        }
        return null;
    }
}
