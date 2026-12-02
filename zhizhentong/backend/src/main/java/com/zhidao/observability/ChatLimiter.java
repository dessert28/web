package com.zhidao.observability;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * 三层限流 —— 对照 frontend/server/limit.ts。
 *
 * <p><b>为什么这个必须先有。</b>每轮对话都要调大模型。只要演示地址在外面可达，
 * 一个循环脚本几十秒就能把额度刷空，而账单是真人付的。功能缺失最坏是"不好用"，
 * 额度被刷空最坏是"演示当天服务直接停摆"。
 *
 * <p>三层各防一种情况：
 * <ol>
 *   <li><b>单 IP 滑窗</b>（默认 20 次/分钟）—— 防一个人反复点、防脚本循环
 *   <li><b>全局日额度</b>（默认 500）—— 单 IP 挡不住换 IP 的攻击，日总量是硬上限，损失封顶
 *   <li><b>并发上限</b>（默认 8）—— 模型调用是长连接（SSE），并发打满会同时拖垮内存与上游配额
 * </ol>
 *
 * <p><b>为什么写内存、不上 Redis：</b>多实例部署时各算各的，额度需要乘实例数。
 * 但当前是单实例（docs/10 明确不引 Redis）。与其为"将来可能的分布式"引一个现在用不上的
 * 依赖，不如把"单实例"这个前提写清楚。真要多实例时，本类接口不变，换实现即可。
 *
 * <p><b>并发安全的做法：</b>整个 {@link #enter} 用 {@code synchronized} 包住。
 * 单实例 + 并发上限 8，锁竞争在微秒级，可忽略；换来的是计数器绝对正确 ——
 * 这是"会真实亏钱"的模块，不值得为几分之一微秒引入无锁数据结构的正确性风险。
 *
 * <p>一个实例代表一个"额度桶"。对话与报告各用各的桶（见 {@code LimiterConfig}）：
 * 一次报告解读的额度消耗接近一轮对话，共用桶会让用户连着看几份报告就把当日问诊额度耗光，
 * 那时候他会以为"AI 坏了"。
 */
public class ChatLimiter {

    /** 单 IP 滑窗长度 */
    private static final long WINDOW_MS = 60_000L;

    /** 桶数量超过这个值就顺手清一次过期条目，防止被大量伪造 IP 顶爆内存 */
    private static final int SWEEP_THRESHOLD = 5_000;

    public static final String REASON_RATE = "rate";
    public static final String REASON_QUOTA = "quota";
    public static final String REASON_CONCURRENCY = "concurrency";

    private final String name;
    private final int perIpPerMinute;
    private final int dailyQuota;
    private final int maxConcurrent;
    private final boolean trustProxy;
    private final LongSupplier clock;

    private final Map<String, Deque<Long>> buckets = new HashMap<>();
    private String todayKey = "";
    private long usedToday = 0;
    private int inflight = 0;

    public ChatLimiter(String name, int perIpPerMinute, int dailyQuota,
                       int maxConcurrent, boolean trustProxy, LongSupplier clock) {
        this.name = name;
        this.perIpPerMinute = perIpPerMinute;
        this.dailyQuota = dailyQuota;
        this.maxConcurrent = maxConcurrent;
        this.trustProxy = trustProxy;
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    public String name() {
        return name;
    }

    public boolean trustProxy() {
        return trustProxy;
    }

    /**
     * 申请一次额度。返回值一定要关（或在拒绝时忽略）——
     * 成功时持有的是一个"并发名额"的租约，不关就等于永久占用。
     */
    public synchronized Lease enter(String ip) {
        long now = clock.getAsLong();
        String today = LocalDate.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault()).toString();
        if (!today.equals(todayKey)) {
            todayKey = today;
            usedToday = 0;
        }

        // 判定顺序：并发 → 额度 → 单 IP。都是"先算便宜的"，被拒时给出的理由也更贴近真实原因
        if (maxConcurrent > 0 && inflight >= maxConcurrent) {
            return Lease.denied(REASON_CONCURRENCY, "当前使用人数较多，请稍后再试", 5);
        }
        if (dailyQuota > 0 && usedToday >= dailyQuota) {
            return Lease.denied(REASON_QUOTA, "今日 AI 使用额度已用完，明日恢复", secondsUntilTomorrow(now));
        }

        String key = (ip == null || ip.isBlank()) ? "unknown" : ip;
        int remaining = -1;
        if (perIpPerMinute > 0) {
            Deque<Long> hits = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
            long from = now - WINDOW_MS;
            while (!hits.isEmpty() && hits.peekFirst() <= from) {
                hits.pollFirst();
            }
            if (hits.size() >= perIpPerMinute) {
                /*
                 * 重试秒数取"最早那次点击过期还要多久"，而不是固定 60。
                 * 固定值会让第 20 次点击后立刻重试的用户白等一整分钟 ——
                 * 边界上体验差得很明显。
                 */
                long earliest = hits.peekFirst();
                int retry = (int) Math.max(1, (earliest + WINDOW_MS - now + 999) / 1000);
                return Lease.denied(REASON_RATE, "请求过于频繁，请 " + retry + " 秒后再试", retry);
            }
            hits.addLast(now);
            remaining = perIpPerMinute - hits.size();
        }

        inflight++;
        usedToday++;
        sweepIfNeeded(now);
        return Lease.granted(this, remaining);
    }

    /** 由 {@link Lease#close()} 回调；重复调用不会把 inflight 减成负数 */
    synchronized void release() {
        if (inflight > 0) {
            inflight--;
        }
    }

    /** 供健康检查/指标端点展示，不含任何用户文本 */
    public synchronized Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("inflight", inflight);
        m.put("usedToday", usedToday);
        m.put("dailyQuota", dailyQuota);
        m.put("perIpPerMinute", perIpPerMinute);
        m.put("maxConcurrent", maxConcurrent);
        m.put("ips", buckets.size());
        return m;
    }

    private void sweepIfNeeded(long now) {
        if (buckets.size() <= SWEEP_THRESHOLD) {
            return;
        }
        long from = now - WINDOW_MS;
        buckets.entrySet().removeIf(e -> {
            Deque<Long> hits = e.getValue();
            while (!hits.isEmpty() && hits.peekFirst() <= from) {
                hits.pollFirst();
            }
            return hits.isEmpty();
        });
    }

    private int secondsUntilTomorrow(long now) {
        ZonedDateTime t = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault());
        ZonedDateTime tomorrow = t.toLocalDate().plusDays(1).atStartOfDay(t.getZone());
        long secs = java.time.Duration.between(t, tomorrow).getSeconds();
        return (int) Math.max(1, Math.min(secs, Integer.MAX_VALUE));
    }

    /**
     * 一次额度的租约。
     *
     * <p>SSE 场景下 {@code chain.doFilter} 会在流还没结束时返回，
     * 所以释放不能只放在 filter 的 finally 里 —— 必须由 Controller 把
     * {@code onCompletion / onTimeout / onError} 三个回调都接到 {@link #close()}。
     * 漏掉这一步的症状是"并发数只增不减，几分钟后所有人都被挡"。
     */
    public static final class Lease implements AutoCloseable {

        private final boolean ok;
        private final String reason;
        private final String message;
        private final int retryAfterSec;
        private final int remaining;
        private final Runnable onClose;
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private Lease(boolean ok, String reason, String message, int retryAfterSec,
                      int remaining, Runnable onClose) {
            this.ok = ok;
            this.reason = reason;
            this.message = message;
            this.retryAfterSec = retryAfterSec;
            this.remaining = remaining;
            this.onClose = onClose;
        }

        static Lease granted(ChatLimiter limiter, int remaining) {
            return new Lease(true, null, null, 0, remaining, limiter::release);
        }

        static Lease denied(String reason, String message, int retryAfterSec) {
            return new Lease(false, reason, message, retryAfterSec, 0, null);
        }

        public boolean ok() {
            return ok;
        }

        public String reason() {
            return reason;
        }

        public String message() {
            return message;
        }

        public int retryAfterSec() {
            return retryAfterSec;
        }

        public int remaining() {
            return remaining;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true) && onClose != null) {
                onClose.run();
            }
        }
    }
}
