package com.zhidao.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.service.HospitalToolClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class McpStdioClientTest {

    private final HospitalToolClient fallback = new HospitalToolClient() {
        @Override
        public List<Map<String, Object>> listTools() {
            return List.of(Map.of("name", "fallback_tool"));
        }

        @Override
        public ToolResult callTool(String name, Map<String, Object> args) {
            return ToolResult.ok("fallback-ok");
        }
    };

    private static String javaBin() {
        return System.getProperty("java.home") + "/bin/java";
    }

    @Test
    @DisplayName("stdio 正常握手/列工具/调用工具")
    void stdioWorks() {
        var client = new McpStdioClient("stdio", javaBin(),
                List.of("-cp", System.getProperty("java.class.path"), "com.zhidao.mcp.TestMcpMain", "normal"),
                fallback, new ObjectMapper(), 3000);
        try {
            var tools = client.listTools();
            assertEquals("list_slots", tools.get(0).get("name"));
            var r = client.callTool("list_slots", Map.of());
            assertEquals("ok", r.status());
            assertTrue(String.valueOf(r.data()).contains("stdio-ok"));
        } finally {
            client.close();
        }
    }

    @Test
    @DisplayName("超时/启动失败自动降级 inproc，不抛异常")
    void fallbackOnTimeout() {
        var client = new McpStdioClient("stdio", javaBin(),
                List.of("-cp", System.getProperty("java.class.path"), "com.zhidao.mcp.TestMcpMain", "hang"),
                fallback, new ObjectMapper(), 300);
        try {
            assertEquals("fallback_tool", client.listTools().get(0).get("name"));
            assertEquals("ok", client.callTool("list_slots", Map.of()).status());
            assertFalse(client.useStdio());
        } finally {
            client.close();
        }

        var bad = new McpStdioClient("stdio", "no-such-command-xyz", List.of(),
                fallback, new ObjectMapper(), 300);
        assertEquals("fallback_tool", bad.listTools().get(0).get("name"));
    }

    @Test
    @DisplayName("transport=inproc 时不启动子进程，直接用 fallback")
    void inprocUsesFallback() {
        var client = new McpStdioClient("inproc", "no-such-command", List.of(),
                fallback, new ObjectMapper(), 300);
        assertEquals("fallback_tool", client.listTools().get(0).get("name"));
        assertFalse(client.useStdio());
    }
}
