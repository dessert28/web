package com.zhidao.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.mcp.McpStdioClient;
import com.zhidao.service.HospitalToolClient;
import com.zhidao.service.InProcHospitalToolClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.Arrays;
import java.util.List;

/**
 * 主链路院方工具客户端选择：
 * 默认 inproc；配置 zhidao.mcp.transport=stdio 时通过 McpStdioClient 启动独立 MCP 子进程，
 * 握手失败/超时自动降级到 inproc。
 */
@Configuration
public class HospitalToolClientConfig {

    @Bean
    @Primary
    public HospitalToolClient hospitalToolClient(
            InProcHospitalToolClient inProc,
            ObjectMapper objectMapper,
            @Value("${zhidao.mcp.transport:inproc}") String transport,
            @Value("${zhidao.mcp.command:java}") String command,
            @Value("${zhidao.mcp.args:}") String args,
            @Value("${zhidao.mcp.timeout-ms:10000}") long timeoutMs) {
        List<String> argList = args == null || args.isBlank()
                ? List.of()
                : Arrays.stream(args.trim().split("\\s+")).filter(s -> !s.isBlank()).toList();
        return new McpStdioClient(transport, command, argList, inProc, objectMapper, timeoutMs);
    }
}
