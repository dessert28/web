package com.zjsru.service;

/**
 * 一轮历史对话的最小数据结构。
 *
 * <p>放在 service 包而不是 controller 包：控制器依赖服务，服务不反向依赖控制器。
 * role 取 {@code user} / {@code assistant}，content 必须是原文（不能是展示用 HTML）。</p>
 */
public record ChatTurn(String role, String content) {
}
