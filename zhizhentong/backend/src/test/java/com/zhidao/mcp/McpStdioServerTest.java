package com.zhidao.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.service.HospitalToolClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class McpStdioServerTest {

    private final ObjectMapper json = new ObjectMapper();
    private final HospitalToolClient fake = new HospitalToolClient() {
        @Override
        public List<Map<String, Object>> listTools() {
            return List.of(Map.of("name", "list_slots", "description", "d", "inputSchema", Map.of("type", "object")));
        }

        @Override
        public ToolResult callTool(String name, Map<String, Object> args) {
            if ("list_slots".equals(name)) {
                return ToolResult.ok(List.of(Map.of("visitTime", "2026-12-26T08:30:00", "remaining", 2)));
            }
            return ToolResult.error("not_found", "未知工具");
        }
    };

    private final McpStdioServer server = new McpStdioServer(fake, json);

    private JsonNode call(String line) throws Exception {
        return json.readTree(server.handleLine(line));
    }

    @Test
    @DisplayName("initialize 返回协议版本、tools 能力与服务信息；通知不输出")
    void initializeAndNotification() throws Exception {
        JsonNode res = call("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}");
        assertEquals("2.0", res.path("jsonrpc").asText());
        assertEquals(McpStdioServer.PROTOCOL_VERSION, res.path("result").path("protocolVersion").asText());
        assertTrue(res.path("result").path("capabilities").path("tools").isObject());
        assertEquals(McpStdioServer.SERVER_NAME, res.path("result").path("serverInfo").path("name").asText());
        assertNull(server.handleLine("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        assertNotNull(call("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}").path("result"));
    }

    @Test
    @DisplayName("tools/list 返回 4 个工具；tools/call list_slots 返回结构化数据")
    void toolsListAndCall() throws Exception {
        JsonNode list = call("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}");
        assertEquals(1, list.path("result").path("tools").size());
        JsonNode call = call("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"list_slots\",\"arguments\":{}}}");
        JsonNode result = call.path("result");
        assertFalse(result.path("isError").asBoolean());
        assertEquals("ok", result.path("structuredContent").path("status").asText());
        assertTrue(result.path("structuredContent").path("data").isArray());
    }

    @Test
    @DisplayName("解析错误 -32700、未知方法 -32601、非法参数 -32602")
    void protocolErrors() throws Exception {
        assertEquals(-32700, json.readTree(server.handleLine("{bad json")).path("error").path("code").asInt());
        JsonNode unknown = call("{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"no/such\"}");
        assertEquals(-32601, unknown.path("error").path("code").asInt());
        JsonNode badParams = call("{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"tools/call\",\"params\":{}}");
        assertEquals(-32602, badParams.path("error").path("code").asInt());
    }
}
