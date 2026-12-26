package com.zhidao.mcp;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class HospitalToolClientTest {

    @Autowired
    private com.zhidao.service.InProcHospitalToolClient tools;

    @Test
    @DisplayName("列出 4 个院方工具，list_slots 返回号源，未知工具返回错误")
    void listAndCall() {
        var defs = tools.listTools();
        assertEquals(4, defs.size());
        assertEquals(java.util.Set.of("list_slots", "hold_slot", "list_hospitals", "list_hospital_catalog"),
                defs.stream().map(m -> String.valueOf(m.get("name"))).collect(java.util.stream.Collectors.toSet()));

        String date = LocalDate.now().plusDays(1).toString();
        var r = tools.callTool("list_slots", Map.of(
                "hospitalCode", "Z2-JFL", "department", "心血管内科", "date", date));
        assertEquals("ok", r.status());
        assertInstanceOf(java.util.List.class, r.data());
        assertFalse(((java.util.List<?>) r.data()).isEmpty());

        var bad = tools.callTool("no_such_tool", Map.of());
        assertEquals("error", bad.status());
        assertEquals("not_found", bad.reason());

        var catalog = tools.callTool("list_hospital_catalog", Map.of());
        assertEquals("ok", catalog.status());
    }
}
