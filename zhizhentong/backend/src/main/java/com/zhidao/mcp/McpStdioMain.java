package com.zhidao.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.ZhidaoApplication;
import com.zhidao.service.HospitalToolClient;
import com.zhidao.service.InProcHospitalToolClient;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/** MCP stdio 独立进程入口：stdout 只走 JSON-RPC，日志全部重定向到 stderr。 */
public final class McpStdioMain {

    private McpStdioMain() {
    }

    public static void main(String[] args) {
        PrintStream protocolOut = System.out;
        System.setOut(System.err);
        ConfigurableApplicationContext ctx = new SpringApplicationBuilder(ZhidaoApplication.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "spring.autoconfigure.exclude="
                                + "com.github.xiaoymin.knife4j.spring.configuration.Knife4jAutoConfiguration,"
                                + "com.github.xiaoymin.knife4j.spring.configuration.insight.Knife4jInsightAutoConfiguration")
                .logStartupInfo(false)
                .bannerMode(org.springframework.boot.Banner.Mode.OFF)
                .run(args);
        try {
            ObjectMapper json = ctx.getBean(ObjectMapper.class);
            HospitalToolClient tools = ctx.getBean(InProcHospitalToolClient.class);
            McpStdioServer server = new McpStdioServer(tools, json);
            server.serve(
                    new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
                    new PrintWriter(protocolOut, true, StandardCharsets.UTF_8));
        } finally {
            ctx.close();
        }
        System.exit(0);
    }
}
