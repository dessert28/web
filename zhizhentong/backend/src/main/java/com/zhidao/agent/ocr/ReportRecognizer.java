package com.zhidao.agent.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zhidao.agent.LlmConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 报告图识别 —— VLM 读化验单，对照 frontend/server/ocr/recognize.ts。
 *
 * <p><b>这是整个系统里唯一把"非文本内容"发出设备的路径。</b>
 * 文本路径的原文从不离开设备；图片必须离开才能被识别。所以用户的预期是：
 * 图片会发送给模型服务商，界面上要明写这一点，并建议先自行遮挡手写内容。
 * 说"我们什么都不会传"是假的，说清楚才可信。
 *
 * <p><b>为什么不用 Spring AI 的 ChatClient：</b>M5 的 {@code OpenAiChatModel}
 * 对 multimodal content 的支持不可靠，而且拿不到 {@code thinking} 这类厂商私有字段 ——
 * 那个字段不关，DeepSeek 的 max_tokens 会被 reasoning_content 吃光，content 返回空。
 * 所以这里直接发 OpenAI 兼容 JSON，与 {@code LlmConfigController.listModels()} 同一套写法。
 *
 * <p><b>提示词只做一件事：抄下来。</b>不让模型解读、判断、给建议 ——
 * 一旦它开始解释，我们就要为那些解释负责，而它能看到的只是图片。
 * 判断与把关在 Reviewer 那一层。
 */
@Slf4j
@Component
public class ReportRecognizer {

    /** 支持的图片类型 */
    private static final Pattern IMAGE_MIME = Pattern.compile("^image/(png|jpe?g|webp)$", Pattern.CASE_INSENSITIVE);

    /** 超过这个大小的 base64 请求体过大，模型也未必看得清（与前端 4MB 上限一致） */
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    /** 化验项上限：一份化验单通常不超过 30 项，超出说明模型在编 */
    private static final int MAX_ITEMS = 30;
    private static final int MAX_PARAMS = 10;

    /** 九种报告类型，与前端 lib/health/reports.ts 的 ReportKind 对齐 */
    private static final List<String> ALLOWED_KINDS = List.of(
            "LAB", "XRAY", "CT", "MRI", "ULTRASOUND", "ECG", "ENDOSCOPY", "PATHOLOGY", "OTHER");

    public record LabItem(String name, String value, String reference) {}

    public record ParamItem(String name, String value) {}

    /** 失败原因：unsupported（图不对）/ unconfigured（没配模型）/ failed（调不通或读不出） */
    public enum Reason {
        UNSUPPORTED, UNCONFIGURED, FAILED;

        public String code() {
            return name().toLowerCase();
        }
    }

    public record Result(boolean ok, String reason, String message,
                         String kind, String title, String findings, String conclusion,
                         List<LabItem> items, List<ParamItem> params, String rawText) {

        public static Result fail(Reason reason, String message) {
            return new Result(false, reason.code(), message, null, null, null, null,
                    List.of(), List.of(), null);
        }
    }

    private final LlmConfigService config;
    private final ObjectMapper objectMapper;

    public ReportRecognizer(LlmConfigService config, ObjectMapper objectMapper) {
        this.config = config;
        this.objectMapper = objectMapper;
    }

    /**
     * 识图。所有失败都返回 {@link Result}，不抛异常 ——
     * 前端只需要"成功给结构化结果，失败给一句能读懂的话"。
     */
    public Result recognize(String base64, String mimeType, int byteSize) {
        if (mimeType == null || !IMAGE_MIME.matcher(mimeType).matches()) {
            return Result.fail(Reason.UNSUPPORTED,
                    "暂不支持 " + (mimeType == null || mimeType.isBlank() ? "这种" : mimeType)
                            + " 格式的图片。请提供 PNG / JPG / WebP。");
        }
        if (byteSize > MAX_BYTES) {
            return Result.fail(Reason.UNSUPPORTED,
                    "图片超过 " + (MAX_BYTES / 1024 / 1024) + " MB，请压缩后再上传。");
        }
        if (!config.isVisionConfigured()) {
            return Result.fail(Reason.UNCONFIGURED, "未配置视觉模型，图片识别不可用。");
        }

        String content;
        try {
            content = callVision(base64, mimeType);
        } catch (HttpStatusCodeException e) {
            int status = e.getStatusCode().value();
            log.warn("[ocr] 识别服务返回 {}", status);
            String extra = (status == 401 || status == 403) ? "模型密钥可能已失效。" : "可以改用文字或 PDF 上传。";
            return Result.fail(Reason.FAILED, "识别服务返回 " + status + "。" + extra);
        } catch (ResourceAccessException e) {
            boolean timeout = e.getCause() instanceof java.net.SocketTimeoutException
                    || String.valueOf(e.getMessage()).toLowerCase().contains("timed out");
            log.warn("[ocr] 识别服务不可达 timeout={}", timeout);
            return Result.fail(Reason.FAILED, timeout
                    ? "识别超时，图片可能过大或网络较慢。可以压缩后重试。"
                    : "识别服务不可达，请稍后重试或改用文字上传。");
        } catch (Exception e) {
            log.warn("[ocr] 识别异常 type={}", e.getClass().getSimpleName());
            return Result.fail(Reason.FAILED, "识别失败，请稍后重试或改用文字上传。");
        }

        if (content == null || content.isBlank()) {
            return Result.fail(Reason.FAILED, "识别服务没有返回内容，请重试。");
        }

        JsonNode parsed = extractJson(objectMapper, content);
        String kind = normalizeKind(parsed);
        String title = strField(parsed, "title", 120);
        String findings = strField(parsed, "findings", 2000);
        String conclusion = strField(parsed, "conclusion", 1200);
        List<LabItem> items = normalizeItems(parsed);
        List<ParamItem> params = normalizeParams(parsed);

        /*
         * 什么才算识别成功？
         *
         * 第一版只认 items 非空，于是 X 线、CT、心电图全部被判成失败 ——
         * 它们本来就没有"项目 + 数值"这种结构。正确判据是任意一类有实质内容。
         */
        boolean hasContent = !items.isEmpty()
                || !params.isEmpty()
                || (findings != null && findings.length() >= 4)
                || (conclusion != null && conclusion.length() >= 2);
        if (!hasContent) {
            return Result.fail(Reason.FAILED,
                    "没能从这张图里读出报告内容。请确认图片是检查报告、拍摄清晰，或手动录入。");
        }

        String rawText = buildOcrText(title, findings, conclusion, items, params);
        return new Result(true, null, null, kind, title, findings, conclusion, items, params, rawText);
    }

    /* ==================== 调模型 ==================== */

    private String callVision(String base64, String mimeType) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        // "所见"段落常常很长，比文本请求给得宽
        factory.setReadTimeout(60_000);

        String model = config.visionModel();
        String key = config.visionApiKey().orElse("");

        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("model", model);
        payload.put("max_tokens", 2000);
        payload.put("temperature", 0);

        ObjectNode message = payload.putArray("messages").addObject();
        message.put("role", "user");
        var contentArray = message.putArray("content");
        contentArray.addObject().put("type", "text").put("text", PROMPT);
        var imagePart = contentArray.addObject();
        imagePart.put("type", "image_url");
        // 必须是完整 data URI：前端已经切掉了前缀，拼错会 400 或让模型"看不见图"
        imagePart.putObject("image_url")
                .put("url", "data:" + mimeType + ";base64," + base64);

        /*
         * 关思考只对 DeepSeek 类网关注入（auto 模式判断 host）。
         * 无条件带会让 OpenAI 严格模式对未知顶层字段直接 400。
         */
        if (config.visionDisableThinking()) {
            payload.putObject("thinking").put("type", "disabled");
        }

        String url = config.normalizedVisionBaseUrl() + "/v1/chat/completions";
        String body = RestClient.builder().requestFactory(factory).build()
                .post().uri(url)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload.toString())
                .retrieve().body(String.class);

        JsonNode root = readTree(body);
        return root.path("choices").path(0).path("message").path("content").asText("");
    }

    private JsonNode readTree(String body) {
        try {
            return body == null || body.isBlank()
                    ? objectMapper.createObjectNode()
                    : objectMapper.readTree(body);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    /* ==================== 纯函数（离线可测） ==================== */

    /**
     * 从模型输出里抠 JSON。
     *
     * <p>模型常把 JSON 包在 ```json 里，或前后加一句解释，直接 parse 会失败 ——
     * 所以先找代码围栏，再退化成"最外层的 {...}"。
     */
    public static JsonNode extractJson(ObjectMapper mapper, String text) {
        if (text == null) return mapper.createObjectNode();
        String candidate = text;
        int fence = text.indexOf("```");
        if (fence >= 0) {
            int nl = text.indexOf('\n', fence);
            int close = text.indexOf("```", fence + 3);
            if (nl > 0 && close > nl) {
                candidate = text.substring(nl + 1, close);
            }
        }
        int start = candidate.indexOf('{');
        int end = candidate.lastIndexOf('}');
        if (start < 0 || end <= start) return mapper.createObjectNode();
        try {
            return mapper.readTree(candidate.substring(start, end + 1));
        } catch (Exception e) {
            return mapper.createObjectNode();
        }
    }

    /** 类型归一：模型可能返回中文或写错，统一收敛到九类白名单 */
    public static String normalizeKind(JsonNode parsed) {
        if (parsed == null) return "OTHER";
        String raw = parsed.path("kind").asText("");
        if (raw.isBlank()) return "OTHER";
        String up = raw.trim().toUpperCase().replaceAll("[\\s-]+", "_");
        if (ALLOWED_KINDS.contains(up)) return up;
        // "X-Ray" 归一后是 X_RAY，去掉下划线才是 XRAY —— 这是模型最常写的拼法之一
        String squeezed = up.replace("_", "");
        if (ALLOWED_KINDS.contains(squeezed)) return squeezed;

        if (Pattern.compile("化验|检验|生化|血常规|尿常规").matcher(raw).find()) return "LAB";
        if (Pattern.compile("X\\s*线|X光|胸片|DR", Pattern.CASE_INSENSITIVE).matcher(raw).find()) return "XRAY";
        if (Pattern.compile("CT", Pattern.CASE_INSENSITIVE).matcher(raw).find()) return "CT";
        if (Pattern.compile("磁共振|MRI", Pattern.CASE_INSENSITIVE).matcher(raw).find()) return "MRI";
        if (Pattern.compile("超声|彩超|B超").matcher(raw).find()) return "ULTRASOUND";
        if (Pattern.compile("心电图|ECG", Pattern.CASE_INSENSITIVE).matcher(raw).find()) return "ECG";
        if (Pattern.compile("内镜|胃镜|肠镜").matcher(raw).find()) return "ENDOSCOPY";
        if (Pattern.compile("病理").matcher(raw).find()) return "PATHOLOGY";
        return "OTHER";
    }

    public static List<LabItem> normalizeItems(JsonNode parsed) {
        List<LabItem> out = new ArrayList<>();
        if (parsed == null) return out;
        JsonNode items = parsed.path("items");
        if (!items.isArray()) return out;
        for (JsonNode it : items) {
            String name = it.path("name").asText("").trim();
            String value = it.path("value").asText("").trim();
            // 项目名与数值都为空的行没有意义
            if (name.isEmpty() && value.isEmpty()) continue;
            String ref = it.path("reference").asText("").trim();
            out.add(new LabItem(name, value, ref.isEmpty() ? null : ref));
            if (out.size() >= MAX_ITEMS) break;
        }
        return out;
    }

    public static List<ParamItem> normalizeParams(JsonNode parsed) {
        List<ParamItem> out = new ArrayList<>();
        if (parsed == null) return out;
        JsonNode params = parsed.path("params");
        if (!params.isArray()) return out;
        for (JsonNode p : params) {
            String name = p.path("name").asText("").trim();
            String value = p.path("value").asText("").trim();
            if (name.isEmpty() || value.isEmpty()) continue;
            out.add(new ParamItem(name, value));
            if (out.size() >= MAX_PARAMS) break;
        }
        return out;
    }

    private static String strField(JsonNode parsed, String key, int maxLen) {
        if (parsed == null) return null;
        String t = parsed.path(key).asText("").trim();
        if (t.isEmpty()) return null;
        return t.length() > maxLen ? t.substring(0, maxLen) : t;
    }

    /**
     * 把结构化结果拼成规范文本，入库为 ocrText。
     *
     * <p><b>顺序必须固定：名称 → 所见 → 数值/参数 → 结论。</b>
     * 下游用「所见…后接结论标记」切段，把结论放到所见前面就会错位。
     *
     * <p>标题统一成「检查所见」「检查结论」：各家原文五花八门
     * （X线所见 / 影像表现 / 超声提示 / 内镜诊断），归一化后下游只认一种写法。
     */
    public static String buildOcrText(String title, String findings, String conclusion,
                                      List<LabItem> items, List<ParamItem> params) {
        List<String> lines = new ArrayList<>();
        if (title != null && !title.isBlank()) {
            lines.add("检查名称：" + title);
        }
        if (findings != null && !findings.isBlank()) {
            lines.add("检查所见：" + findings.replaceAll("\\s+", " ").trim());
        }
        if (items != null) {
            for (LabItem it : items) {
                String ref = it.reference() == null ? "" : "（参考范围 " + it.reference() + "）";
                lines.add((it.name() + " " + it.value() + ref).trim());
            }
        }
        /*
         * 参数一行放完，避免被当成「所见」段的一部分。
         * 但要**去掉已在所见里出现过**的：心电图的「心电图特征」段本来就把
         * 心率、PR、QRS 写了一遍，再列一次会让同一组数字在文本里出现两遍，
         * 界面上看着像两组不同参数。
         */
        if (params != null && !params.isEmpty()) {
            String flat = (findings == null ? "" : findings).replaceAll("\\s+", "");
            List<String> extra = new ArrayList<>();
            for (ParamItem p : params) {
                String v = p.value().replaceAll("\\s+", "");
                if (!v.isEmpty() && !flat.contains(v)) {
                    extra.add(p.name() + " " + p.value());
                }
            }
            if (!extra.isEmpty()) {
                lines.add(String.join("  ", extra));
            }
        }
        if (conclusion != null && !conclusion.isBlank()) {
            lines.add("检查结论：" + conclusion.replaceAll("\\s+", " ").trim());
        }
        return String.join("\n", lines);
    }

    /**
     * 提示词 —— 逐字沿用旧实现（那份是踩过"影像报告被当化验单抽成散词"之后定的）。
     * 不要"顺手优化"措辞：改一句就可能让模型开始解释图片。
     */
    private static final String PROMPT = """
            这是一张医疗检查报告的照片。请只做文字转录，不要解读、不要给建议、不要下结论。

            第一步：判断报告类型 kind，取值只能是：
              LAB 化验单（有项目名+数值+参考范围）
              XRAY X线/DR/胸片   CT   MRI 磁共振
              ULTRASOUND 超声/彩超/B超
              ECG 心电图
              ENDOSCOPY 内镜/胃镜/肠镜
              PATHOLOGY 病理
              OTHER 其他或无法判断

            第二步：输出 JSON，字段含义如下：
            {
              "kind": "上面九种之一",
              "title": "检查名称，如「胸部CT平扫」",
              "findings": "「所见/表现/描述/特征」段落的原文（化验单留空）",
              "conclusion": "「结论/诊断/提示/意见」段落的原文",
              "items": [{"name":"项目名","value":"数值+单位","reference":"参考范围"}]，仅化验单填写，其他留空数组,
              "params": [{"name":"心率","value":"72 次/分"}]，心电图/超声的客观参数，没有留空数组
            }

            严格要求：
            1. 只抄图上真实存在的内容，看不清就留空，绝不编造。
            2. findings 和 conclusion 要抄完整，不要截断、不要改写措辞。
            3. 不要输出任何解释性文字，只输出 JSON。""";
}
