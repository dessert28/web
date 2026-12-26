package com.zhidao.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.service.HospitalToolClient;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 行分隔 JSON-RPC 2.0 MCP stdio 服务端（协议版本 2024-11-05）。 */
public final class McpStdioServer {

    public static final String PROTOCOL_VERSION = "2024-11-05";
    public static final String SERVER_NAME = "zhidao-hospital-mcp";
    public static final String SERVER_VERSION = "0.1.0";

    private final HospitalToolClient tools;
    private final ObjectMapper json;

    public McpStdioServer(HospitalToolClient tools, ObjectMapper json) {
        this.tools = tools;
        this.json = json;
    }

    public void serve(BufferedReader in, PrintWriter out) {
        String line;
        try {
            while ((line = in.readLine()) != null) {
                String response = handleLine(line);
                if (response != null) {
                    out.println(response);
                    out.flush();
                }
            }
        } catch (IOException e) {
            // stdin 关闭即退出，不写 stdout
        }
    }

    /** 处理一行 JSON-RPC 请求；通知（无 id）返回 null 不输出。 */
    public String handleLine(String line) {
        if (line == null || line.isBlank()) return null;
        Map<String, Object> req;
        try {
            Object parsed = json.readValue(line, Object.class);
            if (!(parsed instanceof Map<?, ?> map)) return error(null, -32600, "Invalid Request");
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) map;
            req = m;
        } catch (Exception e) {
            return error(null, -32700, "Parse error");
        }
        Object id = req.get("id");
        String method = req.get("method") instanceof String s ? s : null;
        if (method == null) return id == null ? null : error(id, -32600, "Invalid Request");
        boolean notification = id == null;
        Map<String, Object> params = req.get("params") instanceof Map<?, ?> pm
                ? castMap(pm) : Map.of();
        try {
            return switch (method) {
                case "initialize" -> notification ? null : result(id, initializeResult());
                case "notifications/initialized", "notifications/cancelled" -> null;
                case "ping" -> notification ? null : result(id, Map.of());
                case "tools/list" -> notification ? null : result(id, Map.of("tools", tools.listTools()));
                case "tools/call" -> notification ? null : result(id, callTool(params));
                default -> notification ? null : error(id, -32601, "Method not found: " + method);
            };
        } catch (IllegalArgumentException e) {
            return notification ? null : error(id, -32602, e.getMessage());
        } catch (Exception e) {
            return notification ? null : error(id, -32603, "Internal error");
        }
    }

    private Map<String, Object> initializeResult() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", PROTOCOL_VERSION);
        result.put("capabilities", Map.of("tools", Map.of()));
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("name", SERVER_NAME);
        info.put("version", SERVER_VERSION);
        result.put("serverInfo", info);
        return result;
    }

    private Map<String, Object> callTool(Map<String, Object> params) {
        String name = params.get("name") instanceof String s ? s : null;
        if (name == null || name.isBlank()) throw new IllegalArgumentException("缺少 name");
        Map<String, Object> args = params.get("arguments") instanceof Map<?, ?> am
                ? castMap(am) : Map.of();
        HospitalToolClient.ToolResult r = tools.callTool(name, args);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", r.status());
        if (r.data() != null) payload.put("data", r.data());
        if (r.reason() != null) payload.put("reason", r.reason());
        if (r.detail() != null) payload.put("detail", r.detail());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("content", List.of(Map.of("type", "text", "text", writeJson(payload))));
        out.put("isError", "error".equals(r.status()));
        out.put("structuredContent", payload);
        return out;
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String result(Object id, Object result) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("jsonrpc", "2.0");
        r.put("id", id);
        r.put("result", result);
        return writeJson(r);
    }

    private String error(Object id, int code, String message) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("code", code);
        e.put("message", message);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("jsonrpc", "2.0");
        r.put("id", id);
        r.put("error", e);
        return writeJson(r);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

    /** 独立运行入口用的 stdin/stdout 版本。 */
    public void serveStdio() {
        serve(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
                new PrintWriter(System.out, true, StandardCharsets.UTF_8));
    }
}
