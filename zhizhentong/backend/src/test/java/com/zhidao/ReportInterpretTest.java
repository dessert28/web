package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ReportInterpretTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private JsonNode postJson(Map<String, Object> body, int expectStatus) throws Exception {
        String out = mvc.perform(post("/api/report/interpret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().is(expectStatus))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(out);
    }

    @Test
    @DisplayName("无 Key 肺结节报告：命中 kb-026，3-6 个月复查按下界生成草稿且不落库")
    void noKeyLungNodule() throws Exception {
        String text = "胸部CT平扫\n检查所见：右肺上叶磨玻璃结节，直径约 4mm。\n结论：右肺上叶磨玻璃结节，建议 3-6 个月复查。";
        JsonNode root = postJson(Map.of("text", text, "fileName", "chest-ct.txt"), 200);
        assertThat(root.path("ok").asBoolean()).isTrue();
        JsonNode parsed = root.path("parsed");
        assertThat(parsed.path("kind").asText()).isEqualTo("CT");
        assertThat(parsed.path("bodyPart").asText()).isEqualTo("胸部");
        assertThat(parsed.path("needsFollowUp").asBoolean()).isTrue();
        assertThat(root.path("termsUnavailable").path("reason").asText()).isEqualTo("no_model");
        assertThat(root.path("sources").toString()).contains("kb-026");
        JsonNode draft = root.path("reminderDraft");
        assertThat(draft.path("draftOnly").asBoolean()).isTrue();
        assertThat(draft.path("shouldRemind").asBoolean()).isTrue();
        LocalDate expected = LocalDate.now().plusMonths(3);
        assertThat(draft.path("suggestedDate").asText()).isEqualTo(expected.toString());
        assertThat(draft.path("detail").asText()).contains("不会自动创建");
        assertThat(root.path("caveat").asText()).contains("不构成诊断或治疗建议");
    }

    @Test
    @DisplayName("正常表述不生成复查草稿；空输入 400")
    void normalAndBadInput() throws Exception {
        JsonNode normal = postJson(Map.of("text", "胸部CT\n结论：未见明显异常"), 200);
        assertThat(normal.path("parsed").path("needsFollowUp").asBoolean()).isFalse();
        assertThat(normal.path("reminderDraft").isMissingNode()
                || normal.path("reminderDraft").isNull()).isTrue();

        JsonNode bad = postJson(Map.of("text", "   "), 400);
        assertThat(bad.path("reason").asText()).isEqualTo("bad_input");
    }
}
