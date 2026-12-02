package com.zhidao.observability;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 对话入口的三层限流 —— 对照 frontend/server/routes/chat.ts 开头的 limiter.enter 段。
 *
 * <p><b>关键难点：SSE 的租约不能在 finally 里释放。</b>
 * Spring MVC 的 {@code SseEmitter} 让 {@code chain.doFilter} 在流还没结束时就已经返回，
 * 所以 finally 里 close 会在用户还在等回答时就把并发名额放掉 —— 并发上限形同虚设。
 * 这里的做法是：把租约放进 request attribute，交棒给 {@link com.zhidao.controller.ChatController}，
 * 由它注册到 emitter 的三个回调；Controller 拿走时会把 attribute 清掉，
 * 本 filter 的 finally 只在"Controller 没接管"（校验失败 400/413）时才释放。
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    public static final String LEASE_ATTR = "chat.limit.lease";

    private final ChatLimiter limiter;
    private final ChatMetrics metrics;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(@Qualifier("chatLimiter") ChatLimiter limiter,
                           ChatMetrics metrics, ObjectMapper objectMapper) {
        this.limiter = limiter;
        this.metrics = metrics;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("POST".equalsIgnoreCase(request.getMethod())
                && "/api/chat".equals(request.getRequestURI()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        ChatLimiter.Lease lease = limiter.enter(ClientIp.of(request, limiter.trustProxy()));
        if (!lease.ok()) {
            /*
             * 被挡回去的请求也要进指标：否则运维看到的是"成功率 100%、
             * 每秒 0 个请求"，而真实情况是所有人都在被限流 —— 那比没有指标更糟。
             */
            metrics.record(ChatMetrics.OUTCOME_LIMITED, 0, null);
            metrics.bump("limit." + lease.reason());
            writeLimited(response, lease);
            return;
        }
        request.setAttribute(LEASE_ATTR, lease);
        try {
            chain.doFilter(request, response);
        } finally {
            /*
             * Controller 接管后会自己 removeAttribute，这里看到 null 就说明
             * 租约已经交给 SSE 回调管理，不能提前释放。
             */
            if (request.getAttribute(LEASE_ATTR) != null) {
                request.removeAttribute(LEASE_ATTR);
                lease.close();
            }
        }
    }

    private void writeLimited(HttpServletResponse response, ChatLimiter.Lease lease) throws IOException {
        response.setStatus(429);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Retry-After", String.valueOf(lease.retryAfterSec()));
        Map<String, Object> body = new LinkedHashMap<>();
        // 形状沿用旧 BFF：前端/脚本读到 error=rate_limited 就知道是限流，不是故障
        body.put("error", "rate_limited");
        body.put("reason", lease.reason());
        body.put("message", lease.message());
        body.put("retryAfterSec", lease.retryAfterSec());
        response.getOutputStream().write(
                objectMapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8));
    }
}
