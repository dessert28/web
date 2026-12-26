package com.zhidao.service;

import java.util.List;
import java.util.Map;

/** 院方工具客户端抽象（支持 inproc 与 MCP stdio 两种传输）。 */
public interface HospitalToolClient {

    record ToolResult(String status, Object data, String reason, String detail) {
        public static ToolResult ok(Object data) {
            return new ToolResult("ok", data, null, null);
        }

        public static ToolResult empty(String reason) {
            return new ToolResult("empty", null, reason, null);
        }

        public static ToolResult error(String reason, String detail) {
            return new ToolResult("error", null, reason, detail);
        }
    }

    List<Map<String, Object>> listTools();

    ToolResult callTool(String name, Map<String, Object> args);
}
