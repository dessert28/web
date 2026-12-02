package com.zhidao.controller;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

/**
 * 模型权重代理：白名单、穿越防护、缓存命中、Content-Type、与 SPA 不抢路由。
 *
 * <p>上游指向一个必然连不上的地址 —— 这样"返回 403 而不是 502"就能证明
 * 请求根本没发出去（白名单真的挡住了），比断言一个状态码有说服力得多。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ModelProxyTest {

    private static final String REPO = "Xenova/distilbert-base-multilingual-cased-ner-hrl";
    private static final Path CACHE = Path.of(System.getProperty("java.io.tmpdir"),
            "zhidao-model-proxy-" + UUID.randomUUID());

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("zhidao.model-proxy.origin", () -> "http://127.0.0.1:1");
        registry.add("zhidao.model-proxy.cache-dir", CACHE::toString);
    }

    @AfterAll
    static void cleanup() throws Exception {
        if (!Files.exists(CACHE)) return;
        try (var walk = Files.walk(CACHE)) {
            walk.sorted((a, b) -> b.getNameCount() - a.getNameCount()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                    // 测试清理失败不影响结论
                }
            });
        }
    }

    @Autowired
    private MockMvc mockMvc;

    /**
     * StreamingResponseBody 是异步响应：必须先 asyncStarted，再 asyncDispatch，
     * 否则拿到的是"还没写 body"的初始响应（状态 200、内容为空）。
     */
    /**
     * 直接取响应：模型文件用 FileSystemResource 同步返回（流式写在转换器里），
     * 不进 async —— 少一层时序就少一类"测不到"的问题。
     */
    private org.springframework.test.web.servlet.MvcResult fetch(String path) throws Exception {
        return mockMvc.perform(get(path)).andReturn();
    }

    private static String cacheName(String rel) {
        return (REPO + "__" + rel).replace('/', '_');
    }

    private static void seed(String rel, String content) throws Exception {
        Files.createDirectories(CACHE);
        Files.writeString(CACHE.resolve(cacheName(rel)), content, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("非白名单仓库 → 403，且没有发出上游请求")
    void rejectsForeignRepo() throws Exception {
        var res = mockMvc.perform(get("/evil-org/evil-repo/resolve/main/config.json"))
                .andReturn().getResponse();
        // origin 指向不可达地址：能拿到 403 而不是 502，说明请求根本没发出去
        org.assertj.core.api.Assertions.assertThat(res.getStatus()).isEqualTo(403);
        org.assertj.core.api.Assertions.assertThat(res.getContentAsString())
                .contains("repo_not_allowed");
    }

    @Test
    @DisplayName("非模型文件扩展名 → 403")
    void rejectsForeignExtension() throws Exception {
        var res = mockMvc.perform(get("/" + REPO + "/resolve/main/config.exe"))
                .andReturn().getResponse();
        org.assertj.core.api.Assertions.assertThat(res.getStatus()).isEqualTo(403);
        org.assertj.core.api.Assertions.assertThat(res.getContentAsString())
                .contains("ext_not_allowed");
    }

    @Test
    @DisplayName("路径穿越 → 拿不到 200")
    void rejectsTraversal() throws Exception {
        int code = mockMvc.perform(get("/" + REPO + "/resolve/main/../../etc/passwd"))
                .andReturn().getResponse().getStatus();
        // 可能被容器层拦成 400/404，也可能被我们拦成 403 —— 只要不是 200 就说明没漏
        org.assertj.core.api.Assertions.assertThat(code).isNotEqualTo(200);
    }

    @Test
    @DisplayName("缓存命中：不碰上游也能返回，并标 hit")
    void servesFromCache() throws Exception {
        seed("config.json", "{\"model_type\":\"bert\"}");
        org.springframework.test.web.servlet.MvcResult res =
                fetch("/" + REPO + "/resolve/main/config.json");

        org.assertj.core.api.Assertions.assertThat(res.getResponse().getStatus()).isEqualTo(200);
        org.assertj.core.api.Assertions.assertThat(res.getResponse().getHeader("X-Zhidao-Cache")).isEqualTo("hit");
        org.assertj.core.api.Assertions.assertThat(res.getResponse().getContentType())
                .startsWith("application/json");
        org.assertj.core.api.Assertions.assertThat(res.getResponse().getContentAsString())
                .contains("bert");
    }

    @Test
    @DisplayName("Content-Type 按扩展名给：txt 是文本，onnx 是二进制")
    void contentTypeByExtension() throws Exception {
        seed("vocab.txt", "咳嗽\n头晕\n");
        String txt = fetch("/" + REPO + "/resolve/main/vocab.txt").getResponse().getContentType();
        org.assertj.core.api.Assertions.assertThat(txt).startsWith("text/plain");

        seed("model.onnx", "fake-binary");
        String onnx = fetch("/" + REPO + "/resolve/main/model.onnx").getResponse().getContentType();
        org.assertj.core.api.Assertions.assertThat(onnx).startsWith("application/octet-stream");
    }

    @Test
    @DisplayName("与 SPA 兜底不抢路由：模型路径不能返回 index.html")
    void doesNotFallIntoMakeupFallback() throws Exception {
        seed("tokenizer.json", "{\"version\":\"1.0\"}");
        String type = fetch("/" + REPO + "/resolve/main/tokenizer.json").getResponse().getContentType();
        // 退回 SPA 的症状是 text/html —— 那会让 tokenizer 解析失败，
        // 而报错点离真正的原因隔了两层
        org.assertj.core.api.Assertions.assertThat(type).doesNotStartWith("text/html");
    }
}
