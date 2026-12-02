package com.zhidao.observability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 环形指标窗口：容量、分位数取法、成功率口径。
 */
class ChatMetricsTest {

    @Test
    @DisplayName("窗口满了以后 size 恒定，旧样本被覆盖")
    void ringIsBounded() {
        ChatMetrics m = new ChatMetrics(3);
        for (int i = 0; i < 10; i++) {
            m.record(ChatMetrics.OUTCOME_OK, i, "llm");
        }
        Map<String, Object> w = (Map<String, Object>) m.summary().get("window");
        assertThat(w.get("size")).isEqualTo(3);
        assertThat(w.get("capacity")).isEqualTo(3);
        // 覆盖后只剩最后三次：7 8 9
        assertThat(m.rawDurations()).containsExactly(7L, 8L, 9L);
    }

    @Test
    @DisplayName("P50/P95 取法与旧版一致：排序后 floor(p/100*n)")
    void percentiles() {
        ChatMetrics m = new ChatMetrics(10);
        for (long d : new long[]{40, 10, 30, 20}) {
            m.record(ChatMetrics.OUTCOME_OK, d, "llm");
        }
        Map<String, Object> chat = (Map<String, Object>) m.summary().get("chat");
        Map<String, Object> lat = (Map<String, Object>) chat.get("latencyMs");
        // 排序后 [10,20,30,40]；p50 → idx2 = 30；p95 → idx3 = 40
        assertThat(lat.get("p50")).isEqualTo(30L);
        assertThat(lat.get("p95")).isEqualTo(40L);
        assertThat(lat.get("max")).isEqualTo(40L);
    }

    @Test
    @DisplayName("成功率分母不含被限流的请求")
    void successRateExcludesLimited() {
        ChatMetrics m = new ChatMetrics(10);
        m.record(ChatMetrics.OUTCOME_OK, 100, "llm");
        m.record(ChatMetrics.OUTCOME_OK, 100, "llm");
        m.record(ChatMetrics.OUTCOME_FAILED, 100, "llm");
        for (int i = 0; i < 50; i++) {
            m.record(ChatMetrics.OUTCOME_LIMITED, 0, null);
        }
        Map<String, Object> chat = (Map<String, Object>) m.summary().get("chat");
        assertThat(chat.get("ok")).isEqualTo(2L);
        assertThat(chat.get("failed")).isEqualTo(1L);
        assertThat(chat.get("limited")).isEqualTo(50L);
        // 2/3 而不是 2/53 —— 被挡回去的请求没进模型，算进分母会让"限流生效"看起来像"服务不稳"
        assertThat(chat.get("successRate")).isEqualTo(0.6667);
    }

    @Test
    @DisplayName("限流不产生时延样本（否则 P95 会被拉低，看起来变快了）")
    void limitedHasNoLatency() {
        ChatMetrics m = new ChatMetrics(10);
        m.record(ChatMetrics.OUTCOME_OK, 500, "llm");
        m.record(ChatMetrics.OUTCOME_LIMITED, 0, null);
        assertThat(m.rawDurations()).containsExactly(500L);
    }

    @Test
    @DisplayName("空窗口：分位数为 null，成功率也是 null，不是 0")
    void emptyWindow() {
        ChatMetrics m = new ChatMetrics(10);
        Map<String, Object> chat = (Map<String, Object>) m.summary().get("chat");
        Map<String, Object> lat = (Map<String, Object>) chat.get("latencyMs");
        assertThat(lat.get("p50")).isNull();
        // 0% 成功率会让人以为"全挂了"，"还没数据"必须和"全失败"区分开
        assertThat(chat.get("successRate")).isNull();
    }

    @Test
    @DisplayName("计数器按 key 自增，reset 后清空")
    void countersAndReset() {
        ChatMetrics m = new ChatMetrics(10);
        m.bump("history.saved");
        m.bump("history.saved");
        m.bump("limit.rate");
        Map<String, Object> c = (Map<String, Object>) m.summary().get("counters");
        assertThat(c.get("history.saved")).isEqualTo(2L);
        assertThat(c.get("limit.rate")).isEqualTo(1L);

        m.reset();
        assertThat(((Map<?, ?>) m.summary().get("counters"))).isEmpty();
        assertThat(((Map<?, ?>) m.summary().get("window")).get("size")).isEqualTo(0);
    }

    @Test
    @DisplayName("降级分布单独统计 llm / rule")
    void degradeModes() {
        ChatMetrics m = new ChatMetrics(10);
        m.record(ChatMetrics.OUTCOME_OK, 10, "llm");
        m.record(ChatMetrics.OUTCOME_OK, 10, "rule");
        m.record(ChatMetrics.OUTCOME_OK, 10, "rule");
        Map<String, Object> modes = m.modes();
        assertThat(modes.get("llm")).isEqualTo(1);
        assertThat(modes.get("rule")).isEqualTo(2);
    }
}
