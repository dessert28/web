package com.zhidao.controller;

import com.zhidao.agent.LlmConfigService;
import com.zhidao.agent.RedactionService;
import com.zhidao.agent.ocr.ReportRecognizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 报告图识别端点 —— 对照 frontend/server/routes/ocr.ts 的 POST /report。
 *
 * <p>这是唯一会把图像交给模型服务商的路径（像素没法在浏览器里脱敏）。
 * 出关口必须再做一次脱敏：rawText 直接来自模型，可能抄进证件号/手机号。
 *
 * <p>边界：图片不落盘、不记日志内容，日志只有 mimeType 与字节数。
 *
 * <p>没配视觉模型时返回 {@code reason=unverified} 而不是假装成功，也不是
 * {@code unconfigured} —— "没配"和"配了但认不出"要能分开，否则排查方向会错。
 */
@Slf4j
@RestController
@RequestMapping("/api/ocr")
public class OcrController {

    private static final int MAX_BODY = 6 * 1024 * 1024;
    private static final Set<String> ALLOWED_MIME = Set.of("image/png", "image/jpeg", "image/jpg", "image/webp");

    private final LlmConfigService config;
    private final RedactionService redaction;
    private final ReportRecognizer recognizer;

    public OcrController(LlmConfigService config, RedactionService redaction,
                         ReportRecognizer recognizer) {
        this.config = config;
        this.redaction = redaction;
        this.recognizer = recognizer;
    }

    public record OcrBody(String base64, String mimeType, Integer byteSize) {}

    @PostMapping("/report")
    public ResponseEntity<Map<String, Object>> recognize(@RequestBody(required = false) OcrBody body) {
        if (body == null || body.base64() == null || body.mimeType() == null) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", "base64 与 mimeType 必填"));
        }
        if (body.base64().length() > MAX_BODY) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "message", "图片过大"));
        }
        if (!ALLOWED_MIME.contains(body.mimeType().toLowerCase(Locale.ROOT))) {
            // 只记类型，不记图片内容
            log.warn("[ocr] 不支持的图片类型: {}", body.mimeType());
            return ResponseEntity.ok(Map.of("ok", false, "reason", "unsupported",
                    "message", "只支持 PNG / JPEG / WebP 格式的图片"));
        }

        if (!config.isVisionConfigured()) {
            log.warn("[ocr] 未配置视觉模型，mime={} bytes={}", body.mimeType(), body.byteSize());
            return ResponseEntity.ok(Map.of("ok", false, "reason", "unverified",
                    "message", "未配置视觉模型（ZHIDAO_LLM_VISION_MODEL / ZHIDAO_LLM_VISION_API_KEY），"
                            + "报告图识别暂不可用。可以改用文字或 PDF 上传。"));
        }

        int byteSize = body.byteSize() != null
                ? body.byteSize()
                : (int) Math.min(Integer.MAX_VALUE, (long) body.base64().length() * 3 / 4);
        ReportRecognizer.Result r = recognizer.recognize(body.base64(), body.mimeType(), byteSize);
        log.info("[ocr] 识别结束 ok={} kind={} reason={}", r.ok(), r.kind(), r.reason());

        if (!r.ok()) {
            Map<String, Object> fail = new LinkedHashMap<>();
            fail.put("ok", false);
            fail.put("reason", r.reason());
            fail.put("message", r.message());
            return ResponseEntity.ok(fail);
        }

        Map<String, Object> masked = maskOutput(r.rawText());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("kind", r.kind());
        // 标题/所见/结论也过一遍脱敏：模型可能把报告抬头的姓名电话一起抄下来
        out.put("title", r.title() == null ? null : redaction.redact(r.title()).text());
        out.put("findings", r.findings() == null ? null : redaction.redact(r.findings()).text());
        out.put("conclusion", r.conclusion() == null ? null : redaction.redact(r.conclusion()).text());
        out.put("items", r.items());
        out.put("params", r.params());
        out.put("text", masked.get("text"));
        out.put("maskedCount", masked.get("maskedCount"));
        return ResponseEntity.ok(out);
    }

    /** 出关脱敏 —— 保证 rawText 里的证件号/手机号不落库 */
    public Map<String, Object> maskOutput(String rawText) {
        RedactionService.RedactionResult masked = redaction.redact(rawText == null ? "" : rawText);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("text", masked.text());
        out.put("maskedCount", masked.hits().size());
        return out;
    }
}
