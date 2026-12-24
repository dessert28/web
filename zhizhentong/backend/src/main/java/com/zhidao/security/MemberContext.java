package com.zhidao.security;

import com.zhidao.common.BizException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 家庭/代管成员上下文。
 *
 * <p>前端在请求头 {@code X-Member-Id} 中带上当前选择的家庭成员 id；
 * 空/0 = 患者本人（memberId=null）。真正的归属校验由 FamilyMemberService
 * 按当前登录 user_id 做，绝不信任头里的 id 本身。
 */
public final class MemberContext {

    public static final String HEADER = "X-Member-Id";

    private MemberContext() {
    }

    /** 未登录后台线程/无请求上下文时返回 null（视为本人）。 */
    public static Long raw() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes sra)) {
            return null;
        }
        HttpServletRequest req = sra.getRequest();
        String value = req.getHeader(HEADER);
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            long id = Long.parseLong(value.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            throw new BizException(40001, "X-Member-Id 格式错误");
        }
    }
}
