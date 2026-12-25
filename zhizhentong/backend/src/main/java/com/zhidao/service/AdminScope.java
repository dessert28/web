package com.zhidao.service;

import com.zhidao.common.BizException;

import java.util.Set;

/**
 * 当前管理员的院区数据范围。
 *
 * <p>{@code platform=true} 表示平台管理员（查看全部院区）；
 * 否则只能访问 {@link #hospitalCodes()} 里的院区。
 */
public record AdminScope(boolean platform, Set<String> hospitalCodes) {

    public static AdminScope platformAdmin() {
        return new AdminScope(true, Set.of());
    }

    public boolean allows(String hospitalCode) {
        return platform || (hospitalCode != null && hospitalCodes.contains(hospitalCode));
    }

    /** 非平台管理员访问未授权院区时统一抛出 403 语义的业务异常 */
    public void requireAllowed(String hospitalCode) {
        if (!allows(hospitalCode)) {
            throw new BizException(40301, "无权访问该院区的数据");
        }
    }

    /**
     * 把请求里可选的 hospitalCode 收敛成查询过滤集合。
     *
     * <ul>
     *   <li>返回 {@code null} = 不加院区过滤（平台管理员看全部）</li>
     *   <li>返回集合 = 查询必须 {@code hospital_code IN (...)}</li>
     * </ul>
     * 院区管理员显式请求未绑定院区时直接拒绝，而不是返回空数据 ——
     * 后者会让人以为"这个院区没有数据"。
     */
    public Set<String> effectiveFilter(String requestedCode) {
        String code = requestedCode == null ? null : requestedCode.trim();
        if (code != null && code.isEmpty()) {
            code = null;
        }
        if (platform) {
            return code == null ? null : Set.of(code);
        }
        if (code == null) {
            return hospitalCodes;
        }
        if (!hospitalCodes.contains(code)) {
            throw new BizException(40301, "无权查看该院区的数据");
        }
        return Set.of(code);
    }
}
