package com.zjsru.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一 JSON 响应：code / msg / data。
 *
 * <p>取自本仓库 2026-11-03 覆盖前的 jsj2434 快照（bak/jsj2434-20261103-100731），
 * 为智能问诊接口恢复该类。前端按 code/msg/data 解析，容器级错误是
 * timestamp/status/error/path，两者不可混用。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {

    private int code;
    private String msg;
    private T data;

    public static <T> Result<T> success(T data) {
        return new Result<>(200, "操作成功", data);
    }

    public static <T> Result<T> fail(String msg) {
        return new Result<>(500, msg, null);
    }
}
