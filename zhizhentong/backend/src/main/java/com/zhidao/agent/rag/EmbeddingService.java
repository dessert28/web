package com.zhidao.agent.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文本向量化：云端 OpenAI 兼容 /embeddings + 本地 FNV-1a 512 维哈希降级。
 * 失败永不抛出，无配置时直接走哈希。
 */
@Slf4j
@Service
public class EmbeddingService {

    public static final int DEFAULT_DIM = 512;
    private static final int MAX_BATCH = 10;
    private static final int MAX_CACHE = 512;

    public record EmbeddingResult(double[] vector, String source) {
    }

    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final int dim;
    private final long timeoutMs;
    private final ObjectMapper json;
    private final Map<String, double[]> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, double[]> eldest) {
                    return size() > MAX_CACHE;
                }
            });

    public EmbeddingService() {
        this("", "https://dashscope.aliyuncs.com/compatible-mode/v1",
                "text-embedding-v3", DEFAULT_DIM, 8000, new ObjectMapper());
    }

    @Autowired
    public EmbeddingService(
            @Value("${zhidao.embedding.api-key:${EMBEDDING_API_KEY:}}") String apiKey,
            @Value("${zhidao.embedding.base-url:${EMBEDDING_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}}") String baseUrl,
            @Value("${zhidao.embedding.model:${EMBEDDING_MODEL:text-embedding-v3}}") String model,
            @Value("${zhidao.embedding.dim:${EMBEDDING_DIM:512}}") int dim,
            @Value("${zhidao.embedding.timeout-ms:${EMBEDDING_TIMEOUT_MS:8000}}") long timeoutMs,
            ObjectMapper json) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.baseUrl = (baseUrl == null ? "" : baseUrl.trim()).replaceAll("/+$", "");
        this.model = model == null || model.isBlank() ? "text-embedding-v3" : model.trim();
        this.dim = dim > 0 ? dim : DEFAULT_DIM;
        this.timeoutMs = timeoutMs > 0 ? timeoutMs : 8000;
        this.json = json == null ? new ObjectMapper() : json;
    }

    public boolean isRemoteConfigured() {
        return !apiKey.isEmpty() && !baseUrl.isEmpty();
    }

    public int dim() {
        return dim;
    }

    public EmbeddingResult embed(String text) {
        String safe = text == null ? "" : text;
        if (!isRemoteConfigured()) return new EmbeddingResult(hashEmbed(safe), "hash");
        String key = baseUrl + "|" + model + "|" + dim + "|" + safe;
        double[] cached = cache.get(key);
        if (cached != null) return new EmbeddingResult(cached, "api");
        try {
            List<double[]> vectors = callApi(List.of(safe));
            if (vectors.size() == 1 && vectors.get(0).length == dim) {
                cache.put(key, vectors.get(0));
                return new EmbeddingResult(vectors.get(0), "api");
            }
        } catch (Exception e) {
            log.warn("[embedding] 云端嵌入失败，回退哈希: {}", e.getClass().getSimpleName());
        }
        return new EmbeddingResult(hashEmbed(safe), "hash");
    }

    public List<EmbeddingResult> embedBatch(List<String> texts) {
        List<String> safe = texts == null ? List.of() : texts;
        if (safe.isEmpty()) return List.of();
        if (!isRemoteConfigured()) {
            return safe.stream().map(t -> new EmbeddingResult(hashEmbed(t == null ? "" : t), "hash")).toList();
        }
        List<EmbeddingResult> out = new ArrayList<>(safe.size());
        for (int i = 0; i < safe.size(); i += MAX_BATCH) {
            List<String> batch = safe.subList(i, Math.min(safe.size(), i + MAX_BATCH));
            try {
                List<double[]> vectors = callApi(batch);
                if (vectors.size() == batch.size() && vectors.stream().allMatch(v -> v.length == dim)) {
                    for (double[] v : vectors) out.add(new EmbeddingResult(v, "api"));
                    continue;
                }
            } catch (Exception e) {
                log.warn("[embedding] 批量嵌入失败，回退哈希: {}", e.getClass().getSimpleName());
            }
            for (String s : batch) out.add(new EmbeddingResult(hashEmbed(s == null ? "" : s), "hash"));
        }
        return out;
    }

    private List<double[]> callApi(List<String> inputs) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("input", inputs);
        body.put("dimensions", dim);
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(Math.min(timeoutMs, 3000))).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/embeddings"))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> res = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + res.statusCode());
        }
        JsonNode root = json.readTree(res.body());
        JsonNode data = root.path("data");
        List<double[]> out = new ArrayList<>();
        for (JsonNode item : data) {
            JsonNode emb = item.path("embedding");
            double[] v = new double[emb.size()];
            for (int i = 0; i < v.length; i++) v[i] = emb.get(i).asDouble();
            out.add(l2Normalize(v));
        }
        return out;
    }

    private static final Pattern HAN = Pattern.compile("[\\u4e00-\\u9fa5]+");
    private static final Pattern LATIN = Pattern.compile("[a-z0-9]+");

    public static double[] hashEmbed(String text) {
        double[] v = new double[DEFAULT_DIM];
        String normalized = (text == null ? "" : text).toLowerCase();
        List<String> features = new ArrayList<>();
        Matcher han = HAN.matcher(normalized);
        while (han.find()) {
            String run = han.group();
            if (run.length() == 1) {
                features.add(run);
            } else {
                for (int i = 0; i < run.length() - 1; i++) features.add(run.substring(i, i + 2));
            }
        }
        Matcher latin = LATIN.matcher(normalized);
        while (latin.find()) features.add(latin.group());
        for (String f : features) {
            int h = fnv1a(f);
            int idx = Integer.remainderUnsigned(h, DEFAULT_DIM);
            int sign = (h & 0x80000000) != 0 ? 1 : -1;
            v[idx] += sign;
        }
        return l2Normalize(v);
    }

    private static int fnv1a(String s) {
        int h = 0x811c9dc5;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 16777619;
        }
        return h;
    }

    public static double[] l2Normalize(double[] v) {
        double normSq = 0;
        for (double x : v) normSq += x * x;
        double norm = Math.sqrt(normSq);
        if (norm == 0 || !Double.isFinite(norm)) return v;
        double[] out = new double[v.length];
        for (int i = 0; i < v.length; i++) out[i] = v[i] / norm;
        return out;
    }

    public static double cosine(double[] a, double[] b) {
        if (a == null || b == null || a.length != b.length) return 0;
        double s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }
}
