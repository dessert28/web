package com.zhidao.agent.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.LlmConfigService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 报告识图的纯函数与失败分类。
 *
 * <p>不发网络请求：JSON 抽取、类型归一、条目清洗、文本拼装全是静态方法，
 * 这些才是"模型返回乱七八糟的东西时会不会崩"的地方。
 * 真正调模型那条路用"不可达地址"验证失败语义（连接立刻被拒，不拖测试）。
 */
class ReportRecognizerTest {

    private static final ObjectMapper M = new ObjectMapper();

    @Test
    @DisplayName("JSON 抽取：代码围栏包裹、前后有解释文字都能抠出来")
    void extractJsonVariants() {
        JsonNode fenced = ReportRecognizer.extractJson(M,
                "这是结果：\n```json\n{\"kind\":\"LAB\",\"items\":[]}\n```\n希望有帮助");
        assertThat(fenced.path("kind").asText()).isEqualTo("LAB");

        JsonNode inline = ReportRecognizer.extractJson(M,
                "好的，我读到了 {\"kind\":\"CT\",\"conclusion\":\"未见异常\"} 以上。");
        assertThat(inline.path("kind").asText()).isEqualTo("CT");
    }

    @Test
    @DisplayName("JSON 抽取：不是 JSON 时返回空对象，不抛")
    void extractJsonGarbage() {
        assertThat(ReportRecognizer.extractJson(M, "抱歉，我看不清这张图").size()).isZero();
        assertThat(ReportRecognizer.extractJson(M, null).size()).isZero();
        assertThat(ReportRecognizer.extractJson(M, "{}").size()).isZero();
    }

    @Test
    @DisplayName("类型归一：九类白名单直接通过")
    void kindWhitelist() {
        for (String k : List.of("LAB", "XRAY", "CT", "MRI", "ULTRASOUND", "ECG", "ENDOSCOPY", "PATHOLOGY", "OTHER")) {
            assertThat(ReportRecognizer.normalizeKind(node("kind", k))).isEqualTo(k);
        }
        // 大小写与连字符都要归一
        assertThat(ReportRecognizer.normalizeKind(node("kind", "x-ray"))).isEqualTo("XRAY");
    }

    @Test
    @DisplayName("类型归一：中文别称兜底映射")
    void kindChineseAliases() {
        assertThat(ReportRecognizer.normalizeKind(node("kind", "血常规化验单"))).isEqualTo("LAB");
        assertThat(ReportRecognizer.normalizeKind(node("kind", "胸部正位片"))).isEqualTo("OTHER");
        assertThat(ReportRecognizer.normalizeKind(node("kind", "胸片"))).isEqualTo("XRAY");
        assertThat(ReportRecognizer.normalizeKind(node("kind", "彩超"))).isEqualTo("ULTRASOUND");
        assertThat(ReportRecognizer.normalizeKind(node("kind", "胃镜"))).isEqualTo("ENDOSCOPY");
        assertThat(ReportRecognizer.normalizeKind(node("kind", "病理报告"))).isEqualTo("PATHOLOGY");
        assertThat(ReportRecognizer.normalizeKind(node("kind", "说不清"))).isEqualTo("OTHER");
    }

    @Test
    @DisplayName("化验项清洗：丢弃空行、上限 30")
    void itemsNormalized() {
        StringBuilder sb = new StringBuilder("{\"items\":[");
        sb.append("{\"name\":\"\",\"value\":\"\"},");
        for (int i = 0; i < 40; i++) {
            sb.append("{\"name\":\"项目").append(i).append("\",\"value\":\"").append(i).append("\"},");
        }
        sb.setLength(sb.length() - 1);
        sb.append("]}");
        List<ReportRecognizer.LabItem> items = ReportRecognizer.normalizeItems(read(sb.toString()));
        assertThat(items).hasSize(30);
        assertThat(items.get(0).name()).isEqualTo("项目0");
    }

    @Test
    @DisplayName("参数清洗：name 与 value 都必填、上限 10")
    void paramsNormalized() {
        StringBuilder sb = new StringBuilder("{\"params\":[");
        sb.append("{\"name\":\"心率\",\"value\":\"\"},");
        for (int i = 0; i < 15; i++) {
            sb.append("{\"name\":\"p").append(i).append("\",\"value\":\"").append(i).append("\"},");
        }
        sb.setLength(sb.length() - 1);
        sb.append("]}");
        List<ReportRecognizer.ParamItem> params = ReportRecognizer.normalizeParams(read(sb.toString()));
        assertThat(params).hasSize(10);
        // 缺 value 的那条被丢掉
        assertThat(params).noneMatch(p -> p.name().equals("心率"));
    }

    @Test
    @DisplayName("拼接文本：顺序固定为 名称 → 所见 → 数值 → 参数 → 结论")
    void ocrTextOrder() {
        String text = ReportRecognizer.buildOcrText("胸部 CT 平扫",
                "双肺纹理清晰，未见明显异常密度影。",
                "胸部 CT 未见明显异常。",
                List.of(new ReportRecognizer.LabItem("空腹血糖", "8.4 mmol/L", "3.9-6.1")),
                List.of(new ReportRecognizer.ParamItem("心率", "72 次/分")));

        String[] lines = text.split("\n");
        assertThat(lines[0]).startsWith("检查名称：");
        assertThat(lines[1]).startsWith("检查所见：");
        assertThat(lines[2]).contains("空腹血糖 8.4 mmol/L").contains("参考范围");
        assertThat(lines[3]).contains("心率 72 次/分");
        assertThat(lines[4]).startsWith("检查结论：");
    }

    @Test
    @DisplayName("拼接文本：参数已在所见里出现过的就不再单列（否则同一组数字出现两遍）")
    void ocrTextDedupesParams() {
        String text = ReportRecognizer.buildOcrText(null,
                "窦性心律，心率 72 次/分，PR 间期 0.16s。",
                null, List.of(),
                List.of(new ReportRecognizer.ParamItem("心率", "72 次/分"),
                        new ReportRecognizer.ParamItem("QRS", "0.09s")));

        // 心率那一行不该再出现；QRS 只在参数里出现一次
        assertThat(text.split("72 次/分", -1)).hasSize(2);
        assertThat(text).contains("QRS 0.09s");
    }

    @Test
    @DisplayName("不支持的图片类型：直接 unsupported，不发起请求")
    void unsupportedMime() {
        LlmConfigService config = new LlmConfigService();
        ReportRecognizer recognizer = new ReportRecognizer(config, M);
        ReportRecognizer.Result r = recognizer.recognize("AAA", "application/pdf", 100);
        assertThat(r.ok()).isFalse();
        assertThat(r.reason()).isEqualTo("unsupported");
        assertThat(r.message()).contains("PNG");
    }

    @Test
    @DisplayName("没配视觉模型：unconfigured，不假装识别")
    void unconfigured() {
        ReportRecognizer recognizer = new ReportRecognizer(new LlmConfigService(), M);
        ReportRecognizer.Result r = recognizer.recognize("AAA", "image/png", 100);
        assertThat(r.ok()).isFalse();
        assertThat(r.reason()).isEqualTo("unconfigured");
    }

    @Test
    @DisplayName("配了 Key 但网关不可达：failed，且给的是能读懂的话")
    void unreachableGateway() {
        LlmConfigService config = new LlmConfigService();
        // 127.0.0.1:1 立刻 connection refused，不会拖测试
        config.setRuntime("sk-fake", "deepseek", "http://127.0.0.1:1", "deepseek-flash");
        ReportRecognizer recognizer = new ReportRecognizer(config, M);

        ReportRecognizer.Result r = recognizer.recognize("AAA", "image/png", 100);
        assertThat(r.ok()).isFalse();
        assertThat(r.reason()).isEqualTo("failed");
        assertThat(r.message()).isNotBlank();
    }

    private static JsonNode node(String key, String value) {
        return M.createObjectNode().put(key, value);
    }

    private static JsonNode read(String json) {
        try {
            return M.readTree(json);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
