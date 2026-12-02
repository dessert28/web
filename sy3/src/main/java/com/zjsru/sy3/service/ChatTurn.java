package com.zjsru.sy3.service;

/**
 * 一轮历史对话的最小数据结构（user / assistant 原文）。
 */
public record ChatTurn(String role, String content) {
}
