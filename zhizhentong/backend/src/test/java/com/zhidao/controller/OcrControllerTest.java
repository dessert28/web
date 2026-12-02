package com.zhidao.controller;

import com.zhidao.agent.LlmConfigService;
import com.zhidao.agent.ocr.ReportRecognizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 识图端点的返回值契约。
 *
 * <p>直接调 Controller 而不是走 MockMvc：这里要断言的是"返回什么字段"，
 * 不是 HTTP 层行为；而且 6MB base64 走一遍序列化毫无意义。
 */
@SpringBootTest
class OcrControllerTest {

    @Autowired
    private OcrController controller;

    @Autowired
    private LlmConfigService config;

    /** 真模型不在这里调 —— 成功路径靠打桩，失败路径由 ReportRecognizerTest 覆盖 */
    @MockBean
    private ReportRecognizer recognizer;

    @AfterEach
    void clear() {
        config.clearRuntime();
    }

    @Test
    @DisplayName("没配视觉模型：reason=unverified，而不是假装识别成功")
    void unverifiedWhenNotConfigured() {
        config.clearRuntime();
        ResponseEntity<Map<String, Object>> res =
                controller.recognize(new OcrController.OcrBody("QUJD", "image/png", 100));

        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).containsEntry("ok", false);
        // unverified ≠ unconfigured：前者是"没配"，后者是"配了但读不出"，排查方向不同
        assertThat(res.getBody()).containsEntry("reason", "unverified");
        assertThat(String.valueOf(res.getBody().get("message"))).contains("ZHIDAO_LLM_VISION");
    }

    @Test
    @DisplayName("不支持的图片类型：unsupported，且不调用模型")
    void unsupportedMime() {
        ResponseEntity<Map<String, Object>> res =
                controller.recognize(new OcrController.OcrBody("QUJD", "application/pdf", 100));
        assertThat(res.getBody()).containsEntry("ok", false);
        assertThat(res.getBody()).containsEntry("reason", "unsupported");
    }

    @Test
    @DisplayName("base64 超长：400")
    void tooLarge() {
        String huge = "A".repeat(6 * 1024 * 1024 + 1);
        ResponseEntity<Map<String, Object>> res =
                controller.recognize(new OcrController.OcrBody(huge, "image/png", 999));
        assertThat(res.getStatusCode().value()).isEqualTo(400);
    }

    @Test
    @DisplayName("识别成功：八个字段齐全，text 已脱敏")
    void successShape() {
        config.setRuntime("sk-fake", "deepseek", "https://api.deepseek.com", "deepseek-flash");
        ReportRecognizer.Result ok = new ReportRecognizer.Result(
                true, null, null, "LAB", "血常规",
                "白细胞计数 11.2×10^9/L，偏高。",
                "白细胞升高，考虑感染可能。",
                List.of(new ReportRecognizer.LabItem("白细胞计数", "11.2×10^9/L", "3.5-9.5")),
                List.of(),
                // 模型把报告抬头的身份证号也抄下来了 —— 出关必须脱敏
                "检查名称：血常规\n患者证件号 110101199003071234\n检查结论：白细胞升高。");
        when(recognizer.recognize(anyString(), anyString(), anyInt())).thenReturn(ok);

        ResponseEntity<Map<String, Object>> res =
                controller.recognize(new OcrController.OcrBody("QUJD", "image/png", 100));

        Map<String, Object> body = res.getBody();
        assertThat(body).containsEntry("ok", true);
        assertThat(body).containsEntry("kind", "LAB");
        assertThat(body).containsEntry("title", "血常规");
        assertThat(body).containsKey("findings");
        assertThat(body).containsKey("conclusion");
        assertThat(body).containsKey("items");
        assertThat(body).containsKey("params");
        assertThat(body).containsKey("text");
        assertThat((Integer) body.get("maskedCount")).isGreaterThan(0);
        assertThat(String.valueOf(body.get("text"))).doesNotContain("110101199003071234");
    }

    @Test
    @DisplayName("识别失败：把可读的原因透传出去，不吞成 500")
    void failurePassesThrough() {
        config.setRuntime("sk-fake", "deepseek", "https://api.deepseek.com", "deepseek-flash");
        when(recognizer.recognize(any(), any(), anyInt()))
                .thenReturn(ReportRecognizer.Result.fail(ReportRecognizer.Reason.FAILED,
                        "识别超时，图片可能过大或网络较慢。"));

        ResponseEntity<Map<String, Object>> res =
                controller.recognize(new OcrController.OcrBody("QUJD", "image/png", 100));
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(res.getBody()).containsEntry("ok", false);
        assertThat(res.getBody()).containsEntry("reason", "failed");
        assertThat(String.valueOf(res.getBody().get("message"))).contains("超时");
    }
}
