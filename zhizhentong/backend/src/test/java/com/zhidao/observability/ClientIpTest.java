package com.zhidao.observability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IP 取值：默认不信可伪造的请求头。
 */
class ClientIpTest {

    @Test
    @DisplayName("trustProxy=false：忽略 X-Forwarded-For 与 X-Real-IP")
    void ignoresForwardHeadersByDefault() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.9");
        req.addHeader("X-Forwarded-For", "1.2.3.4, 5.6.7.8");
        req.addHeader("X-Real-IP", "9.9.9.9");

        // 信任 XFF = 攻击者每请求换一个假 IP = 限流完全失效
        assertThat(ClientIp.of(req, false)).isEqualTo("10.0.0.9");
    }

    @Test
    @DisplayName("trustProxy=true：取 X-Forwarded-For 首段（最左是客户端）")
    void takesFirstForwardedSegment() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.1"); // 反代地址
        req.addHeader("X-Forwarded-For", "203.0.113.7, 10.0.0.1");
        assertThat(ClientIp.of(req, true)).isEqualTo("203.0.113.7");
    }

    @Test
    @DisplayName("trustProxy=true 且没有 XFF 时回退 X-Real-IP")
    void fallsBackToRealIp() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.1");
        req.addHeader("X-Real-IP", "203.0.113.8");
        assertThat(ClientIp.of(req, true)).isEqualTo("203.0.113.8");
    }

    @Test
    @DisplayName("两个头都没有时用 remoteAddr；空请求不抛")
    void plainRemoteAddr() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("192.168.1.5");
        assertThat(ClientIp.of(req, true)).isEqualTo("192.168.1.5");
        assertThat(ClientIp.of(null, true)).isEqualTo("unknown");
    }
}
