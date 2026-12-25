package com.zhidao.mcp;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/** 测试用最小 MCP stdio 进程：normal 正常响应，hang 阻塞不响应。 */
public final class TestMcpMain {
    private TestMcpMain() {
    }

    public static void main(String[] args) throws Exception {
        String mode = args.length > 0 ? args[0] : "normal";
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintWriter out = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
        String line;
        while ((line = in.readLine()) != null) {
            if ("hang".equals(mode)) {
                Thread.sleep(60_000);
            }
            if (line.contains("\"initialize\"")) {
                out.println("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"protocolVersion\":\"2024-11-05\",\"capabilities\":{\"tools\":{}},\"serverInfo\":{\"name\":\"test\",\"version\":\"0.1.0\"}}}");
            } else if (line.contains("\"tools/list\"")) {
                out.println("{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":[{\"name\":\"list_slots\",\"description\":\"d\",\"inputSchema\":{\"type\":\"object\"}}]}}");
            } else if (line.contains("\"tools/call\"")) {
                out.println("{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"content\":[],\"isError\":false,\"structuredContent\":{\"status\":\"ok\",\"data\":[\"stdio-ok\"]}}}");
            }
        }
    }
}
