package com.zhidao.agent;

import com.zhidao.service.HospitalToolClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SchedulerAgentTest {

    @Test
    @DisplayName("排程 Agent 通过 HospitalToolClient 查目录与号源并产出预览卡")
    void usesToolClient() {
        List<String> calls = new ArrayList<>();
        HospitalToolClient tools = new HospitalToolClient() {
            @Override
            public List<Map<String, Object>> listTools() {
                return List.of();
            }

            @Override
            public ToolResult callTool(String name, Map<String, Object> args) {
                calls.add(name);
                if ("list_hospital_catalog".equals(name)) {
                    return ToolResult.ok(List.of(Map.of(
                            "code", "Z2-JFL",
                            "name", "浙大二院（演示）",
                            "departments", List.of("心血管内科"))));
                }
                if ("list_slots".equals(name)) {
                    return ToolResult.ok(List.of(Map.of(
                            "visitTime", "2026-12-26T08:30:00",
                            "doctorName", "演示医生A",
                            "remaining", 1)));
                }
                return ToolResult.error("not_found", name);
            }
        };

        SchedulerAgent.Result r = new SchedulerAgent(new SchedulerIntentParser(), tools)
                .run("帮我挂心血管内科", "心血管内科", List.of("心血管内科"));

        assertEquals(List.of("list_hospital_catalog", "list_slots"), calls);
        assertNotNull(r.preview());
        assertEquals("Z2-JFL", r.preview().get("hospitalCode"));
        assertEquals("2026-12-26T08:30:00", r.preview().get("slot"));
        assertTrue(r.events().stream().anyMatch(e -> "booking_preview_card".equals(e.getType())));
    }

    @Test
    @DisplayName("工具不可用时给出重试提示而不是假装没号")
    void toolErrorFallsBackToCaveat() {
        HospitalToolClient tools = new HospitalToolClient() {
            @Override
            public List<Map<String, Object>> listTools() {
                return List.of();
            }

            @Override
            public ToolResult callTool(String name, Map<String, Object> args) {
                return ToolResult.error("unreachable", "连不上");
            }
        };

        SchedulerAgent.Result r = new SchedulerAgent(new SchedulerIntentParser(), tools)
                .run("帮我挂心血管内科", "心血管内科", List.of());

        assertNull(r.preview());
        assertTrue(r.events().stream().anyMatch(e -> e.getType().equals("caveat")
                && String.valueOf(e.getText()).contains("号源服务暂时连不上")));
    }
}
