package com.zhidao.observability;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 并发名额不会因为校验失败而泄漏。
 *
 * <p>这是限流里最容易写错的一处：Spring MVC 的 {@code SseEmitter} 让
 * {@code chain.doFilter} 在流结束前就返回，所以"在 finally 里释放"看起来对、
 * 实际会让并发上限形同虚设；反过来，如果 Controller 接管了租约却没注册回调，
 * 名额就永远不还，几分钟后所有人都被挡。
 *
 * <p>本用例把并发上限压到 1，用两次必然 400 的请求来验证：如果第一次的名额
 * 没被释放，第二次就会直接 429（concurrency），根本走不到校验那一步。
 */
@SpringBootTest(properties = {
        "zhidao.chat.limit.per-ip-per-minute=1000",
        "zhidao.chat.limit.daily-quota=1000",
        "zhidao.chat.limit.max-concurrent=1"
})
@AutoConfigureMockMvc
class LeaseReleaseTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("校验失败（400）后并发名额被释放，不阻塞后续请求")
    void invalidRequestDoesNotLeakSlot() throws Exception {
        String blank = objectMapper.writeValueAsString(Map.of("text", "   "));
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/chat")
                            .contentType(MediaType.APPLICATION_JSON).content(blank))
                    .andExpect(status().isBadRequest());
        }
        // 三次 400 都通过了限流闸门；若第一次就泄漏，第二次会是 429
        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("text", "我头晕三天了"))))
                .andExpect(request().asyncStarted());
    }
}
