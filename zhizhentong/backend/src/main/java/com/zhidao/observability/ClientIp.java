package com.zhidao.observability;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 取调用方 IP —— 限流的分组键。
 *
 * <p><b>为什么不默认信 {@code X-Forwarded-For}：</b>这个头是客户端可以随便写的。
 * 直连部署时信任它，等于把"每个请求都是新 IP"送给攻击者 —— 限流彻底失效，
 * 而日志里看起来一切正常。旧 TS 版无条件信任 XFF，那是因为它跑在反代后面；
 * 这里改成显式开关，默认关。
 *
 * <p>生产部署在 Nginx / 云负载均衡后面时，必须显式打开
 * {@code ZHIDAO_CHAT_TRUST_PROXY=true}，否则所有请求会被算成同一个 IP（反代的地址），
 * 表现为"第 21 个用户被挡"。
 */
public final class ClientIp {

    private ClientIp() {
    }

    public static String of(HttpServletRequest request, boolean trustProxy) {
        if (request == null) {
            return "unknown";
        }
        if (trustProxy) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                // 取首段：从左到右第一个是客户端，后面是各级代理
                String first = xff.split(",")[0].trim();
                if (!first.isEmpty()) {
                    return first;
                }
            }
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && !realIp.isBlank()) {
                return realIp.trim();
            }
        }
        String remote = request.getRemoteAddr();
        return (remote == null || remote.isBlank()) ? "unknown" : remote;
    }
}
