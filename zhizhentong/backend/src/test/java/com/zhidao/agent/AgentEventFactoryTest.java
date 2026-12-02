package com.zhidao.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.contract.AgentEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 新增两个事件工厂的序列化形状。
 *
 * <p>要守的不是"能转成 JSON"，而是<b>不多吐字段</b>：14 种事件共用同一个
 * {@code AgentEvent} 类，靠 {@code @JsonInclude(NON_NULL)} 把未使用的字段去掉。
 * 一旦哪个字段被意外填上，前端按 type 分支时就会读到别人的载荷。
 */
class AgentEventFactoryTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test
    @DisplayName("review_trace 只带 type/scores/action，不带 token 的 text")
    void reviewTraceShape() throws Exception {
        Map<String, Object> scores = new LinkedHashMap<>();
        scores.put("safety", 1.0);
        scores.put("accuracy", 0.75);
        scores.put("completeness", 0.55);
        scores.put("groundedness", 0.6);

        String json = om.writeValueAsString(AgentEvent.reviewTrace(scores, "pass"));
        assertThat(json).contains("\"type\":\"review_trace\"");
        assertThat(json).contains("\"action\":\"pass\"");
        assertThat(json).contains("\"safety\":1.0");
        assertThat(json).doesNotContain("\"text\"").doesNotContain("\"name\"");
    }

    @Test
    @DisplayName("tool_call 只带 type/name/args")
    void toolCallShape() throws Exception {
        String json = om.writeValueAsString(
                AgentEvent.toolCall("hybrid_search", Map.of("query", "血糖", "limit", 5)));
        assertThat(json).contains("\"type\":\"tool_call\"");
        assertThat(json).contains("\"name\":\"hybrid_search\"");
        assertThat(json).contains("\"limit\":5");
        assertThat(json).doesNotContain("\"text\"").doesNotContain("\"scores\"");
    }

    @Test
    @DisplayName("四维分键名与前端 ReviewScores 一致（全小写）")
    void scoreKeysMatchFrontend() {
        // 前端 types/events.ts 的 ReviewScores 是 safety/accuracy/completeness/groundedness
        Map<String, Object> scores = new LinkedHashMap<>();
        scores.put("safety", 1.0);
        scores.put("accuracy", 0.5);
        scores.put("completeness", 0.5);
        scores.put("groundedness", 0.5);
        AgentEvent ev = AgentEvent.reviewTrace(scores, "retry");
        assertThat(ev.getScores().keySet())
                .containsExactly("safety", "accuracy", "completeness", "groundedness");
    }
}
