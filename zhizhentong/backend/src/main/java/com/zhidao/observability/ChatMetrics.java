package com.zhidao.observability;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * 进程内环形指标 —— 对照 frontend/server/metrics.ts。
 *
 * <p>只记聚合值，<b>不记任何用户文本</b>。这是能公开"成功率/时延"却不会泄露
 * 谁问过什么的前提。
 *
 * <p>窗口固定长度（默认 200 次对话），新样本覆盖最老的。不用累积平均：
 * 累积平均会把"最近十分钟全部超时"这种事故摊薄到看不见。
 *
 * <p>P50/P95 用"排序后取第 floor(p/100*n) 个"，与旧 TS 版逐字一致 ——
 * 统计口径变了，历史数据就没法对照了。
 */
@Component
public class ChatMetrics {

    /** 一次对话的结局 */
    public static final String OUTCOME_OK = "ok";
    public static final String OUTCOME_FAILED = "failed";
    public static final String OUTCOME_LIMITED = "limited";

    private final int ringSize;
    private final long[] durations;
    private final String[] outcomes;
    private final String[] modes;

    private int cursor = 0;
    private int count = 0;

    private final LongAdder ok = new LongAdder();
    private final LongAdder failed = new LongAdder();
    private final LongAdder limited = new LongAdder();
    private final Map<String, LongAdder> counters = new ConcurrentHashMap<>();
    private final long startedAt = System.currentTimeMillis();

    public ChatMetrics(@Value("${zhidao.metrics.ring-size:200}") int ringSize) {
        this.ringSize = Math.max(1, ringSize);
        this.durations = new long[this.ringSize];
        this.outcomes = new String[this.ringSize];
        this.modes = new String[this.ringSize];
    }

    /**
     * 记一次对话结果。
     *
     * @param outcome  ok / failed / limited
     * @param durationMs 本轮耗时；limited 传 0
     * @param mode     llm / rule（本轮是模型答的还是规则兜底的）
     */
    public synchronized void record(String outcome, long durationMs, String mode) {
        switch (outcome) {
            case OUTCOME_FAILED -> failed.increment();
            case OUTCOME_LIMITED -> limited.increment();
            default -> ok.increment();
        }
        if (OUTCOME_LIMITED.equals(outcome)) {
            // 被限流的请求没真的跑，时延样本会把 P95 拉低，看起来"变快了"——那是假的
            return;
        }
        int idx = cursor;
        durations[idx] = Math.max(0, durationMs);
        outcomes[idx] = outcome;
        modes[idx] = mode;
        cursor = (cursor + 1) % ringSize;
        if (count < ringSize) {
            count++;
        }
    }

    /** 自增一个命名计数器，如 limit.rate / history.skipped_anonymous */
    public void bump(String key) {
        counters.computeIfAbsent(key, k -> new LongAdder()).increment();
    }

    public synchronized Map<String, Object> summary() {
        long[] snapshot = new long[count];
        System.arraycopy(durations, 0, snapshot, 0, count);
        Arrays.sort(snapshot);

        long okCount = ok.sum();
        long failedCount = failed.sum();
        long limitedCount = limited.sum();
        long total = okCount + failedCount;

        Map<String, Object> chat = new LinkedHashMap<>();
        chat.put("ok", okCount);
        chat.put("failed", failedCount);
        chat.put("limited", limitedCount);
        // 成功率分母不含 limited：被挡回去的请求没进模型，算进分母会让"限流生效"看起来像"服务不稳"
        chat.put("successRate", total == 0 ? null : round4((double) okCount / total));
        Map<String, Object> latency = new LinkedHashMap<>();
        latency.put("p50", percentile(snapshot, 50));
        latency.put("p95", percentile(snapshot, 95));
        latency.put("max", snapshot.length == 0 ? null : snapshot[snapshot.length - 1]);
        chat.put("latencyMs", latency);

        Map<String, Object> window = new LinkedHashMap<>();
        window.put("size", count);
        window.put("capacity", ringSize);
        window.put("note", "最近 " + ringSize + " 次对话的滚动窗口");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("service", "zhidao-backend");
        out.put("uptimeSec", (System.currentTimeMillis() - startedAt) / 1000);
        out.put("window", window);
        out.put("chat", chat);
        Map<String, Object> c = new LinkedHashMap<>();
        counters.forEach((k, v) -> c.put(k, v.sum()));
        out.put("counters", c);
        return out;
    }

    /** 供降级模式分布展示（llm vs rule），不影响上面的耗时统计 */
    public synchronized Map<String, Object> modes() {
        Map<String, Object> m = new LinkedHashMap<>();
        int llm = 0;
        int rule = 0;
        for (int i = 0; i < count; i++) {
            if ("rule".equals(modes[i])) {
                rule++;
            } else if ("llm".equals(modes[i])) {
                llm++;
            }
        }
        m.put("llm", llm);
        m.put("rule", rule);
        return m;
    }

    public synchronized void reset() {
        cursor = 0;
        count = 0;
        ok.reset();
        failed.reset();
        limited.reset();
        counters.clear();
    }

    /** 与 metrics.ts 的 pct() 同构：index = min(n-1, floor(p/100*n)) */
    private static Long percentile(long[] sorted, int p) {
        if (sorted.length == 0) {
            return null;
        }
        int idx = (int) Math.floor(p / 100.0 * sorted.length);
        idx = Math.min(sorted.length - 1, Math.max(0, idx));
        return sorted[idx];
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    /** 仅供测试观察窗口内的样本，按写入顺序（最老 → 最新） */
    synchronized List<Long> rawDurations() {
        List<Long> l = new ArrayList<>(count);
        // 窗口满后 cursor 指向"最老的那条"，从这里绕一圈才是时间顺序
        int start = (count == ringSize) ? cursor : 0;
        for (int i = 0; i < count; i++) {
            l.add(durations[(start + i) % ringSize]);
        }
        return l;
    }
}
