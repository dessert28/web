package com.zhidao.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * 端侧模型的权重代理 —— 对照旧 BFF 的 routes/models.ts。
 *
 * <p><b>为什么必须有它：</b>浏览器里跑 NER（识别病历里的姓名/地址）要下载
 * Xenova 的 ONNX 权重。直连 HuggingFace 在国内基本不可用；而 transformers.js
 * 拼的是同源路径 {@code /{repo}/resolve/main/{file}}。旧 BFF 提供了一条代理 + 磁盘缓存，
 * BFF 下线后这条路径就没了 —— 端侧 NER 静默降级成规则脱敏，
 * 界面上一切正常，只是识别能力悄悄变差。
 *
 * <p><b>这是一个匿名接口，所以白名单是硬要求</b>：只允许一个仓库、
 * 只允许模型文件扩展名。放开任意路径等于给了攻击者一个公开的 SSRF 跳板。
 */
@Slf4j
@RestController
public class ModelProxyController {

    /** 只代理这一个仓库：端侧 NER 用的就是它 */
    private static final Set<String> ALLOWED_REPOS = Set.of(
            "Xenova/distilbert-base-multilingual-cased-ner-hrl");

    /** 只允许模型文件：配置、权重、词表 */
    private static final Pattern ALLOWED_EXT =
            Pattern.compile("\\.(json|onnx|txt|model|bin)$", Pattern.CASE_INSENSITIVE);

    /** 相对路径只允许这些字符，其余一律拒绝（防止穿越与编码技巧） */
    private static final Pattern SAFE_REL = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._/-]*$");

    private final String origin;
    private final Path cacheDir;

    /** 同一个文件被两个请求同时要时只下一次：129MB 下两遍既慢又占带宽 */
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public ModelProxyController(
            @Value("${zhidao.model-proxy.origin:https://modelscope.cn}") String origin,
            @Value("${zhidao.model-proxy.cache-dir:./.cache/models}") String cacheDir) {
        this.origin = origin.replaceAll("/+$", "");
        this.cacheDir = Paths.get(cacheDir).toAbsolutePath().normalize();
    }

    /*
     * 路径必须拆成两段：仓库名里带斜杠（Xenova/xxx），而 Spring 6 的
     * PathPattern 中 {repo} 不跨段（{repo:.+} 也不跨），所以
     * /{org}/{name}/resolve/main/{*file} 是唯一能匹配这个形状的写法。
     *
     * 它和 SpaController 的 /** 有重叠，但字面段更多、优先级更高；
     * ModelProxyTest 里有一条专门钉住"不返回 text/html"。
     */
    @GetMapping("/{org}/{name}/resolve/main/{*file}")
    public ResponseEntity<?> proxy(@PathVariable String org, @PathVariable String name,
                                   @PathVariable String file) {
        String repo = org + "/" + name;
        if (!ALLOWED_REPOS.contains(repo)) {
            return error(403, "repo_not_allowed");
        }

        // capture-all 带前导斜杠
        String rel = file.startsWith("/") ? file.substring(1) : file;
        if (rel.isEmpty() || rel.contains("..") || rel.contains("\\") || !SAFE_REL.matcher(rel).matches()) {
            return error(403, "invalid_path");
        }
        if (!ALLOWED_EXT.matcher(rel).find()) {
            return error(403, "ext_not_allowed");
        }

        Path base = cacheDir;
        String safeName = (repo + "__" + rel).replace('/', '_');
        Path target = base.resolve(safeName).normalize();
        if (!target.startsWith(base)) {
            return error(403, "invalid_path");
        }

        boolean hit = Files.exists(target);
        if (!hit) {
            try {
                Files.createDirectories(base);
                download(repo, rel, target, safeName);
            } catch (UpstreamException e) {
                log.warn("[models] 上游返回 {} repo={} file={}", e.status, repo, rel);
                return error(502, "upstream_unreachable");
            } catch (Exception e) {
                log.warn("[models] 下载失败 type={} file={}", e.getClass().getSimpleName(), rel);
                return error(500, "cache_write_failed");
            }
        }

        MediaType type = mediaType(rel);
        try {
            /*
             * 用 FileSystemResource 而不是 StreamingResponseBody：
             * Spring 的 ResourceHttpMessageConverter 直接按块从磁盘往外写，
             * 内存占用与文件大小无关，但**不需要异步** —— 控制器返回即可，
             * 少一层 async 就少一类"MockMvc 测不到、线上难排查"的时序问题。
             */
            org.springframework.core.io.Resource resource =
                    new org.springframework.core.io.FileSystemResource(target);
            return ResponseEntity.ok()
                    .contentType(type)
                    .contentLength(resource.contentLength())
                    // 内容寻址：同名文件永远同内容，可以放心让浏览器长期缓存
                    .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(365)).cachePublic().immutable())
                    .header("X-Zhidao-Cache", hit ? "hit" : "miss")
                    .body(resource);
        } catch (IOException e) {
            log.warn("[models] 读取缓存失败 file={}", rel);
            return error(500, "cache_read_failed");
        }
    }

    /*
     * Content-Type 必须按扩展名给。一律 application/octet-stream 会让
     * transformers.js 把 config.json 当二进制，最后报 "this.tokenizer is not a function" ——
     * 报错点离真正的原因隔了两层，是旧版踩得最深的一处。
     */
    private MediaType mediaType(String rel) {
        String lower = rel.toLowerCase();
        if (lower.endsWith(".json")) return MediaType.APPLICATION_JSON;
        if (lower.endsWith(".txt")) return new MediaType("text", "plain", StandardCharsets.UTF_8);
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    private String upstreamUrl(String repo, String rel) {
        // 两家的路径约定不同：ModelScope 多一层 /models 且默认分支叫 master
        if (origin.contains("modelscope")) {
            return origin + "/models/" + repo + "/resolve/master/" + rel;
        }
        return origin + "/" + repo + "/resolve/main/" + rel;
    }

    /**
     * 边下边写盘，写完再原子改名。
     *
     * <p>不 readAllBytes：.onnx 有 129MB，两个并发请求就能把堆顶到 300MB+，
     * 而"流式落盘"这四个字也就白写了。
     */
    private void download(String repo, String rel, Path target, String safeName) throws IOException {
        ReentrantLock lock = locks.computeIfAbsent(safeName, k -> new ReentrantLock());
        lock.lock();
        try {
            if (Files.exists(target)) {
                return; // 等锁期间别人已经下完了
            }
            String url = upstreamUrl(repo, rel);
            HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(120_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "zhidao-backend/model-proxy");

            int code = conn.getResponseCode();
            if (code != 200) {
                throw new UpstreamException(code);
            }
            Path tmp = Paths.get(target + ".downloading");
            try (InputStream in = conn.getInputStream()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                // 某些文件系统不支持原子移动，退化成普通移动
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            lock.unlock();
            locks.remove(safeName, lock);
        }
    }

    private ResponseEntity<Map<String, Object>> error(int status, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", reason);
        return ResponseEntity.status(status).body(body);
    }

    private static final class UpstreamException extends RuntimeException {
        final int status;

        UpstreamException(int status) {
            super("upstream " + status);
            this.status = status;
        }
    }
}
