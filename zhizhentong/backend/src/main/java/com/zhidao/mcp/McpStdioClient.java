package com.zhidao.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.service.HospitalToolClient;
import lombok.extern.slf4j.Slf4j;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** MCP stdio 客户端：握手/tools/list/tools/call，超时或失败自动降级到进程内实现。 */
@Slf4j
public class McpStdioClient implements HospitalToolClient {

    private final String transport;
    private final String command;
    private final List<String> args;
    private final HospitalToolClient fallback;
    private final ObjectMapper json;
    private final long timeoutMs;

    private Process process;
    private PrintWriter stdin;
    private final LinkedBlockingQueue<String> lines = new LinkedBlockingQueue<>();
    private final AtomicInteger seq = new AtomicInteger(1);
    private volatile boolean broken = false;

    public McpStdioClient(String transport, String command, List<String> args,
                          HospitalToolClient fallback, ObjectMapper json, long timeoutMs) {
        this.transport = transport == null ? "inproc" : transport.trim().toLowerCase();
        this.command = command == null || command.isBlank() ? "java" : command.trim();
        this.args = args == null ? List.of() : List.copyOf(args);
        this.fallback = fallback;
        this.json = json == null ? new ObjectMapper() : json;
        this.timeoutMs = timeoutMs > 0 ? timeoutMs : 10_000;
    }

    public boolean useStdio() {
        return "stdio".equals(transport) && !broken;
    }

    @Override
    public List<Map<String, Object>> listTools() {
        if (!useStdio()) return fallback.listTools();
        try {
            Map<String, Object> result = call("tools/list", Map.of());
            Object tools = result.get("tools");
            if (tools instanceof List<?> list) {
                List<Map<String, Object>> out = new ArrayList<>();
                for (Object o : list) if (o instanceof Map<?, ?> m) out.add(cast(m));
                return out;
            }
            return fallback.listTools();
        } catch (Exception e) {
            degrade(e);
            return fallback.listTools();
        }
    }

    @Override
    public ToolResult callTool(String name, Map<String, Object> args) {
        if (!useStdio()) return fallback.callTool(name, args);
        try {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("name", name);
            params.put("arguments", args == null ? Map.of() : args);
            Map<String, Object> result = call("tools/call", params);
            Object structured = result.get("structuredContent");
            if (structured instanceof Map<?, ?> m) {
                Map<String, Object> s = cast(m);
                String status = s.get("status") instanceof String st ? st : "error";
                return new ToolResult(status, s.get("data"),
                        s.get("reason") instanceof String r ? r : null,
                        s.get("detail") instanceof String d ? d : null);
            }
            return ToolResult.error("unreachable", "MCP 返回缺少 structuredContent");
        } catch (Exception e) {
            degrade(e);
            return fallback.callTool(name, args);
        }
    }

    private void degrade(Exception e) {
        broken = true;
        close();
        log.warn("[mcp] stdio 客户端失败，降级到 inproc: {}", e.getClass().getSimpleName());
    }

    private synchronized Map<String, Object> call(String method, Map<String, Object> params) throws Exception {
        ensureStarted();
        int id = seq.getAndIncrement();
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("jsonrpc", "2.0");
        req.put("id", id);
        req.put("method", method);
        if (params != null && !params.isEmpty()) req.put("params", params);
        stdin.println(json.writeValueAsString(req));
        stdin.flush();

        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) throw new IllegalStateException("MCP 调用超时: " + method);
            String line = lines.poll(left, TimeUnit.MILLISECONDS);
            if (line == null) throw new IllegalStateException("MCP 调用超时: " + method);
            if (line.isBlank()) continue;
            Object parsed = json.readValue(line, Object.class);
            if (!(parsed instanceof Map<?, ?> msg)) continue;
            Map<String, Object> m = cast(msg);
            if (!(m.get("id") instanceof Number rid) || rid.intValue() != id) continue;
            if (m.get("error") instanceof Map<?, ?> err) {
                throw new IllegalStateException("MCP error: " + err.get("message"));
            }
            if (m.get("result") instanceof Map<?, ?> res) return cast(res);
            throw new IllegalStateException("MCP 返回非法 result");
        }
    }

    private void ensureStarted() throws Exception {
        if (process != null && process.isAlive()) return;
        List<String> cmd = new ArrayList<>();
        cmd.add(command);
        cmd.addAll(args);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        process = pb.start();
        stdin = new PrintWriter(process.getOutputStream(), true, StandardCharsets.UTF_8);
        BufferedReader stdout = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        BufferedReader stderr = new BufferedReader(
                new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8));
        Thread outThread = new Thread(() -> {
            try {
                String l;
                while ((l = stdout.readLine()) != null) lines.offer(l);
            } catch (Exception ignored) {
                // 进程结束
            } finally {
                lines.offer("");
            }
        }, "mcp-stdio-out");
        outThread.setDaemon(true);
        outThread.start();
        Thread errThread = new Thread(() -> {
            try {
                while (stderr.readLine() != null) {
                    // 丢弃服务端 stderr 日志，避免污染协议输出
                }
            } catch (Exception ignored) {
            }
        }, "mcp-stdio-err");
        errThread.setDaemon(true);
        errThread.start();

        // 握手：initialize + notifications/initialized
        int id = seq.getAndIncrement();
        Map<String, Object> init = new LinkedHashMap<>();
        init.put("jsonrpc", "2.0");
        init.put("id", id);
        init.put("method", "initialize");
        init.put("params", Map.of(
                "protocolVersion", McpStdioServer.PROTOCOL_VERSION,
                "capabilities", Map.of(),
                "clientInfo", Map.of("name", "zhidao-server", "version", "0.1.0")));
        stdin.println(json.writeValueAsString(init));
        stdin.flush();
        long deadline = System.currentTimeMillis() + timeoutMs;
        Map<String, Object> initRes = null;
        while (System.currentTimeMillis() < deadline) {
            String line = lines.poll(Math.max(1, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            if (line == null) break;
            if (line.isBlank()) continue;
            Object parsed = json.readValue(line, Object.class);
            if (parsed instanceof Map<?, ?> m) {
                Map<String, Object> mm = cast(m);
                if (mm.get("id") instanceof Number rid && rid.intValue() == id) {
                    if (mm.get("error") != null) throw new IllegalStateException("MCP initialize 失败");
                    initRes = cast(mm);
                    break;
                }
            }
        }
        if (initRes == null || !(initRes.get("result") instanceof Map<?, ?> result)) {
            throw new IllegalStateException("MCP initialize 无响应");
        }
        Map<String, Object> res = cast(result);
        if (!McpStdioServer.PROTOCOL_VERSION.equals(res.get("protocolVersion"))) {
            throw new IllegalStateException("MCP 协议版本不匹配");
        }
        Map<String, Object> notif = new LinkedHashMap<>();
        notif.put("jsonrpc", "2.0");
        notif.put("method", "notifications/initialized");
        stdin.println(json.writeValueAsString(notif));
        stdin.flush();
    }

    public synchronized void close() {
        try {
            if (stdin != null) stdin.close();
        } catch (Exception ignored) {
        }
        if (process != null) process.destroy();
        process = null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }
}
