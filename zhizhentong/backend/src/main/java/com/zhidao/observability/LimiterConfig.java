package com.zhidao.observability;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 两个独立的限流桶。
 *
 * <p>为什么不共用一个桶：一次报告解读的额度消耗接近一轮对话。共用的话，
 * 用户连着看几份报告就把当天的问诊额度用掉了 —— 那时候他会以为"AI 坏了"。
 * 分开计数，被限制时的提示也更准确。
 */
@Configuration
public class LimiterConfig {

    @Bean
    public ChatLimiter chatLimiter(
            @Value("${zhidao.chat.limit.per-ip-per-minute:20}") int perIp,
            @Value("${zhidao.chat.limit.daily-quota:500}") int dailyQuota,
            @Value("${zhidao.chat.limit.max-concurrent:8}") int maxConcurrent,
            @Value("${zhidao.chat.limit.trust-proxy:false}") boolean trustProxy) {
        return new ChatLimiter("chat", perIp, dailyQuota, maxConcurrent, trustProxy, System::currentTimeMillis);
    }

    @Bean
    public ChatLimiter reportLimiter(
            @Value("${zhidao.report.limit.per-ip-per-minute:6}") int perIp,
            @Value("${zhidao.report.limit.daily-quota:200}") int dailyQuota,
            @Value("${zhidao.report.limit.max-concurrent:2}") int maxConcurrent,
            @Value("${zhidao.chat.limit.trust-proxy:false}") boolean trustProxy) {
        return new ChatLimiter("report", perIp, dailyQuota, maxConcurrent, trustProxy, System::currentTimeMillis);
    }
}
