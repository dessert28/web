package com.zhidao.service;

import com.zhidao.adapter.HospitalAdapter;
import com.zhidao.adapter.HospitalAdapterRegistry;
import com.zhidao.common.BizException;
import com.zhidao.dto.BookingRequest;
import com.zhidao.entity.BookingOrder;
import com.zhidao.security.JwtUtil;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 进程内院方工具实现：list_slots / hold_slot / list_hospitals / list_hospital_catalog。 */
@Service
@RequiredArgsConstructor
public class InProcHospitalToolClient implements HospitalToolClient {

    private final HospitalAdapterRegistry adapters;
    private final BookingService bookingService;
    private final JwtUtil jwtUtil;

    @Override
    public List<Map<String, Object>> listTools() {
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(tool("list_slots", "查询某院区某科室在某天的可预约号源。只读，无副作用。",
                Map.of(
                        "hospitalCode", prop("string", "院区编码，如 Z2-JFL"),
                        "department", prop("string", "科室名，如 内分泌科"),
                        "date", prop("string", "就诊日期，格式 YYYY-MM-DD")),
                List.of("hospitalCode", "department", "date")));
        out.add(tool("hold_slot", "占号并创建预约单。写操作，会占用号源，调用前需用户确认。",
                Map.of(
                        "hospitalCode", prop("string", "院区编码"),
                        "department", prop("string", "科室名"),
                        "visitTime", prop("string", "就诊时间，ISO 格式"),
                        "token", prop("string", "用户访问令牌")),
                List.of("hospitalCode", "department", "visitTime", "token")));
        out.add(tool("list_hospitals", "列出已接入的院区编码。只读，无副作用。", Map.of(), List.of()));
        out.add(tool("list_hospital_catalog", "列出已接入院区的编码、展示名与开设科室。只读，无副作用。",
                Map.of(), List.of()));
        return out;
    }

    private static Map<String, Object> tool(String name, String desc,
                                            Map<String, Object> props, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", required);
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("name", name);
        t.put("description", desc);
        t.put("inputSchema", schema);
        return t;
    }

    private static Map<String, Object> prop(String type, String description) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", type);
        p.put("description", description);
        return p;
    }

    @Override
    public ToolResult callTool(String name, Map<String, Object> args) {
        Map<String, Object> safe = args == null ? Map.of() : args;
        try {
            return switch (name == null ? "" : name) {
                case "list_slots" -> listSlots(safe);
                case "hold_slot" -> holdSlot(safe);
                case "list_hospitals" -> listHospitals();
                case "list_hospital_catalog" -> listCatalog();
                default -> ToolResult.error("not_found", "未知工具：" + name);
            };
        } catch (BizException e) {
            String reason = e.getCode() == 40100 ? "unauthorized" : "rejected";
            return ToolResult.error(reason, e.getMessage());
        } catch (Exception e) {
            return ToolResult.error("unreachable", e.getMessage() == null ? "调用失败" : e.getMessage());
        }
    }

    private ToolResult listSlots(Map<String, Object> args) {
        String hospitalCode = str(args.get("hospitalCode"));
        String department = str(args.get("department"));
        String date = str(args.get("date"));
        if (hospitalCode.isEmpty() || department.isEmpty() || date.isEmpty()) {
            return ToolResult.error("not_found", "缺少 hospitalCode / department / date");
        }
        List<HospitalAdapter.Slot> slots = bookingService.querySlots(hospitalCode, department, LocalDate.parse(date));
        if (slots == null || slots.isEmpty()) return ToolResult.empty("该日期没有可预约的号源");
        List<Map<String, Object>> data = new ArrayList<>();
        for (HospitalAdapter.Slot s : slots) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("visitTime", s.visitTime().toString().length() == 16 ? s.visitTime() + ":00" : s.visitTime().toString());
            m.put("doctorName", s.doctorName());
            m.put("remaining", s.remaining());
            data.add(m);
        }
        return ToolResult.ok(data);
    }

    private ToolResult holdSlot(Map<String, Object> args) {
        String token = str(args.get("token"));
        Claims claims = jwtUtil.parse(token);
        if (claims == null || claims.getSubject() == null) {
            return ToolResult.error("unauthorized", "需要有效的用户访问令牌");
        }
        long userId = Long.parseLong(claims.getSubject());
        String hospitalCode = str(args.get("hospitalCode"));
        String department = str(args.get("department"));
        String visitTime = str(args.get("visitTime"));
        BookingOrder order = bookingService.create(userId, new BookingRequest(
                hospitalCode, department, LocalDateTime.parse(visitTime), null, null));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", order.getId());
        data.put("externalOrderNo", order.getExternalOrderNo());
        return ToolResult.ok(data);
    }

    private ToolResult listHospitals() {
        List<String> codes = adapters.codes();
        if (codes.isEmpty()) return ToolResult.empty("没有已接入的院区");
        return ToolResult.ok(codes);
    }

    private ToolResult listCatalog() {
        List<Map<String, Object>> catalog = adapters.catalogs();
        if (catalog.isEmpty()) return ToolResult.empty("没有已接入的院区");
        return ToolResult.ok(catalog);
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}
