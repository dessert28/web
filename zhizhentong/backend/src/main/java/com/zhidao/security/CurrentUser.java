package com.zhidao.security;

import com.zhidao.common.BizException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/**
 * 取当前登录用户 id。
 *
 * <p><b>为什么必须有这个方法</b>：Controller 绝不能从请求参数里读 {@code userId}。
 * 那样任何登录用户改一个数字就能看别人的病历 —— 这是最典型也最容易被
 * 漏掉的越权（IDOR）。用户身份只能来自经过签名校验的令牌。
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** 当前用户 id；未认证时抛 401 语义的业务异常 */
    public static long id() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof Long id)) {
            throw new BizException(40100, "登录已失效，请重新登录");
        }
        return id;
    }

    /**
     * 当前用户 id，未登录返回 empty —— 只给"匿名可用、登录则更好"的端点用。
     *
     * <p>目前只有 POST /api/chat 需要：导诊匿名也能用（第一接触点），
     * 但带令牌访问时要把这轮问答记到本人名下。
     *
     * <p><b>注意：必须在请求线程里调用。</b>SecurityContextHolder 默认是 ThreadLocal，
     * 进了 @Async / 自定义线程池就什么都读不到。
     */
    public static Optional<Long> optionalId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof Long id)) {
            return Optional.empty();
        }
        return Optional.of(id);
    }
}
