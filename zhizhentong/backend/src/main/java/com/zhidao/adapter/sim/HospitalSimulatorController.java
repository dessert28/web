package com.zhidao.adapter.sim;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.common.ApiResult;
import com.zhidao.his.HisSignature;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 仿真院方 HTTP 服务端（仅在 {@code hospital-sim} profile 激活时加载）。
 *
 * <p>严格实现 {@link com.zhidao.adapter.HospitalIntegrationContract} 定义的 4 个端点：
 * <ul>
 *   <li>{@code GET /sim/hospital/departments}</li>
 *   <li>{@code GET /sim/hospital/slots}</li>
 *   <li>{@code POST /sim/hospital/bookings}（含 {@code requestId} 幂等）</li>
 *   <li>{@code POST /sim/hospital/bookings/{orderNo}/cancel}（幂等取消）</li>
 * </ul>
 *
 * <p>默认 profile 下此类不会被注册为 Bean。支持通过 {@code ?fault=slot_full|timeout|internal|bad_sign}
 * 或请求头 {@code X-Sim-Fault} 注入故障，用于验证真实 HTTP 重试与故障分流逻辑。
 */
@Slf4j
@Profile("hospital-sim")
@RestController
@RequestMapping("/sim/hospital")
public class HospitalSimulatorController {

    private static final DateTimeFormatter ISO_DT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final int SLOT_CAPACITY = 3;

    private record DeptMeta(String code, String name, List<String> aliases, int quota) {
    }

    private record BookingRecord(String orderNo, String department, LocalDateTime visitTime, boolean cancelled) {
    }

    private static final List<DeptMeta> DEPARTMENTS = List.of(
            new DeptMeta("D0101", "心血管内科", List.of("心内科", "心脏科"), 4),
            new DeptMeta("D0102", "神经内科", List.of("脑内科"), 4),
            new DeptMeta("D0201", "内分泌科", List.of("糖尿病科"), 3),
            new DeptMeta("D0301", "消化内科", List.of("胃肠科"), 3),
            new DeptMeta("D0302", "呼吸内科", List.of("呼吸科"), 3),
            new DeptMeta("D0303", "肾内科", List.of("肾脏内科"), 2),
            new DeptMeta("D0401", "骨科", List.of(), 2),
            new DeptMeta("D0402", "普外科", List.of("普通外科"), 3),
            new DeptMeta("D0403", "泌尿外科", List.of(), 2),
            new DeptMeta("D0501", "皮肤科", List.of(), 1),
            new DeptMeta("D0601", "全科医学科", List.of("全科"), 3),
            new DeptMeta("D0701", "妇科", List.of(), 2),
            new DeptMeta("D0801", "眼科", List.of(), 3),
            new DeptMeta("D0802", "耳鼻咽喉科", List.of("耳鼻喉科", "五官科"), 3),
            new DeptMeta("D0803", "口腔科", List.of("牙科"), 2),
            new DeptMeta("D0901", "儿科", List.of("小儿科"), 2),
            new DeptMeta("D1001", "临床心理科", List.of("心理科"), 2),
            new DeptMeta("D1002", "精神卫生科", List.of("精神科"), 2)
    );

    private final String expectedAppKey;
    private final String expectedAppSecret;
    private final long timeoutDelayMs;
    private final ObjectMapper objectMapper;

    /** 幂等表：requestId -> orderNo（重复提交返回同一单号，不再扣减剩余号数） */
    private final ConcurrentHashMap<String, String> idempotencyOrders = new ConcurrentHashMap<>();
    /** 已创建的订单：orderNo -> 订单记录 */
    private final ConcurrentHashMap<String, BookingRecord> orders = new ConcurrentHashMap<>();
    /** 各时段已占用的号数：slotKey -> 已占数量 */
    private final ConcurrentHashMap<String, Integer> slotUsedCounts = new ConcurrentHashMap<>();
    private final AtomicLong orderSeq = new AtomicLong(1000);
    private final AtomicInteger bookAttemptCounter = new AtomicInteger(0);
    private final Object bookingLock = new Object();

    public HospitalSimulatorController(
            @Value("${zhidao.hospital.http.app-key:zhidao-demo}") String expectedAppKey,
            @Value("${zhidao.hospital.http.app-secret:zhidao-sim-secret}") String expectedAppSecret,
            @Value("${zhidao.hospital.sim.timeout-delay-ms:5000}") long timeoutDelayMs,
            ObjectMapper objectMapper) {
        this.expectedAppKey = expectedAppKey;
        this.expectedAppSecret = expectedAppSecret;
        this.timeoutDelayMs = timeoutDelayMs;
        this.objectMapper = objectMapper;
    }

    /** 供集成测试观察下单接口被实际调用了多少次（验证重试 / 不重试） */
    public int getBookAttemptCount() {
        return bookAttemptCounter.get();
    }

    /** 供集成测试重置状态 */
    public void resetState() {
        idempotencyOrders.clear();
        orders.clear();
        slotUsedCounts.clear();
        bookAttemptCounter.set(0);
    }

    @GetMapping("/departments")
    public ResponseEntity<ApiResult<?>> departments(
            @RequestHeader(value = "X-App-Key", required = false) String appKey,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Nonce", required = false, defaultValue = "") String nonce,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestParam(value = "fault", required = false) String faultParam,
            @RequestHeader(value = "X-Sim-Fault", required = false) String faultHeader,
            HttpServletRequest request) {

        ResponseEntity<ApiResult<?>> denied = verifyAndCheckFault(
                appKey, timestamp, nonce, signature, "", faultParam, faultHeader, request);
        if (denied != null) {
            return denied;
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (DeptMeta d : DEPARTMENTS) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", d.code());
            m.put("name", d.name());
            m.put("aliases", d.aliases());
            m.put("enabled", true);
            list.add(m);
        }
        return ResponseEntity.ok(ApiResult.ok(list));
    }

    @GetMapping("/slots")
    public ResponseEntity<ApiResult<?>> slots(
            @RequestParam("department") String department,
            @RequestParam("date") String dateStr,
            @RequestHeader(value = "X-App-Key", required = false) String appKey,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Nonce", required = false, defaultValue = "") String nonce,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestParam(value = "fault", required = false) String faultParam,
            @RequestHeader(value = "X-Sim-Fault", required = false) String faultHeader,
            HttpServletRequest request) {

        ResponseEntity<ApiResult<?>> denied = verifyAndCheckFault(
                appKey, timestamp, nonce, signature, "", faultParam, faultHeader, request);
        if (denied != null) {
            return denied;
        }

        DeptMeta dept = findDepartment(department);
        if (dept == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResult.fail(1001, "DEPARTMENT_NOT_FOUND: 科室不存在或未开放预约"));
        }

        LocalDate date;
        try {
            date = LocalDate.parse(dateStr);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResult.fail(40000, "date 格式非法，应为 YYYY-MM-DD"));
        }

        List<LocalDateTime> times = buildSlotTimes(dept.quota(), date);
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < times.size(); i++) {
            LocalDateTime vt = times.get(i);
            int used = slotUsedCounts.getOrDefault(slotKey(dept.name(), vt), 0);
            int remaining = Math.max(0, SLOT_CAPACITY - used);
            Map<String, Object> slot = new LinkedHashMap<>();
            slot.put("visitTime", vt.format(ISO_DT));
            slot.put("doctorName", dept.name() + " · 仿真医生" + (char) ('A' + (i % 3)));
            slot.put("doctorTitle", i % 2 == 0 ? "主任医师" : "副主任医师");
            slot.put("fee", 50);
            slot.put("remaining", remaining);
            slot.put("extCode", "S-" + dept.code() + "-" + vt.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")));
            list.add(slot);
        }
        return ResponseEntity.ok(ApiResult.ok(list));
    }

    @PostMapping("/bookings")
    public ResponseEntity<ApiResult<?>> book(
            @RequestHeader(value = "X-App-Key", required = false) String appKey,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Nonce", required = false, defaultValue = "") String nonce,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestParam(value = "fault", required = false) String faultParam,
            @RequestHeader(value = "X-Sim-Fault", required = false) String faultHeader,
            @RequestBody(required = false) String rawBody,
            HttpServletRequest request) {

        bookAttemptCounter.incrementAndGet();

        String safeBody = rawBody == null ? "" : rawBody;
        ResponseEntity<ApiResult<?>> denied = verifyAndCheckFault(
                appKey, timestamp, nonce, signature, safeBody, faultParam, faultHeader, request);
        if (denied != null) {
            return denied;
        }

        JsonNode body;
        try {
            body = objectMapper.readTree(safeBody);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResult.fail(40000, "请求体 JSON 非法"));
        }

        String requestId = body.path("requestId").asText("");
        String departmentInput = body.path("department").asText("");
        String visitTimeRaw = body.path("visitTime").asText("");
        if (requestId.isBlank() || departmentInput.isBlank() || visitTimeRaw.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResult.fail(40000, "缺少 requestId / department / visitTime"));
        }

        DeptMeta dept = findDepartment(departmentInput);
        if (dept == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResult.fail(1001, "DEPARTMENT_NOT_FOUND: 科室不存在或未开放预约"));
        }

        LocalDateTime visitTime;
        try {
            visitTime = LocalDateTime.parse(visitTimeRaw, ISO_DT);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResult.fail(40000, "visitTime 格式非法"));
        }

        synchronized (bookingLock) {
            String existingOrderNo = idempotencyOrders.get(requestId);
            if (existingOrderNo != null) {
                log.debug("hospital-sim 命中幂等 requestId={} -> orderNo={}", requestId, existingOrderNo);
                return ResponseEntity.ok(ApiResult.ok(bookingData(existingOrderNo, dept.name(), visitTime)));
            }

            List<LocalDateTime> validTimes = buildSlotTimes(dept.quota(), visitTime.toLocalDate());
            if (!validTimes.contains(visitTime)) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResult.fail(1002, "SLOT_NOT_FOUND: 时段不存在或已过期"));
            }

            String key = slotKey(dept.name(), visitTime);
            int used = slotUsedCounts.getOrDefault(key, 0);
            if (used >= SLOT_CAPACITY) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(ApiResult.fail(1003, "SLOT_FULL: 该时段号源已满"));
            }

            slotUsedCounts.put(key, used + 1);
            String orderNo = "SIM-" + orderSeq.incrementAndGet();
            orders.put(orderNo, new BookingRecord(orderNo, dept.name(), visitTime, false));
            idempotencyOrders.put(requestId, orderNo);
            return ResponseEntity.ok(ApiResult.ok(bookingData(orderNo, dept.name(), visitTime)));
        }
    }

    @PostMapping("/bookings/{orderNo}/cancel")
    public ResponseEntity<ApiResult<?>> cancel(
            @PathVariable("orderNo") String orderNo,
            @RequestHeader(value = "X-App-Key", required = false) String appKey,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Nonce", required = false, defaultValue = "") String nonce,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestParam(value = "fault", required = false) String faultParam,
            @RequestHeader(value = "X-Sim-Fault", required = false) String faultHeader,
            @RequestBody(required = false) String rawBody,
            HttpServletRequest request) {

        String safeBody = rawBody == null ? "" : rawBody;
        ResponseEntity<ApiResult<?>> denied = verifyAndCheckFault(
                appKey, timestamp, nonce, signature, safeBody, faultParam, faultHeader, request);
        if (denied != null) {
            return denied;
        }

        synchronized (bookingLock) {
            BookingRecord existing = orders.get(orderNo);
            if (existing != null && !existing.cancelled()) {
                orders.put(orderNo, new BookingRecord(
                        existing.orderNo(), existing.department(), existing.visitTime(), true));
                String key = slotKey(existing.department(), existing.visitTime());
                int used = slotUsedCounts.getOrDefault(key, 0);
                if (used > 0) {
                    slotUsedCounts.put(key, used - 1);
                }
            }
        }
        return ResponseEntity.ok(ApiResult.ok(Map.of("cancelled", true, "orderNo", orderNo)));
    }

    @GetMapping("/queue")
    public ResponseEntity<ApiResult<?>> queue(
            @RequestParam("orderNo") String orderNo,
            @RequestHeader(value = "X-App-Key", required = false) String appKey,
            @RequestHeader(value = "X-Timestamp", required = false) String timestamp,
            @RequestHeader(value = "X-Nonce", required = false, defaultValue = "") String nonce,
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestParam(value = "fault", required = false) String faultParam,
            @RequestHeader(value = "X-Sim-Fault", required = false) String faultHeader,
            HttpServletRequest request) {

        ResponseEntity<ApiResult<?>> denied = verifyAndCheckFault(
                appKey, timestamp, nonce, signature, "", faultParam, faultHeader, request);
        if (denied != null) {
            return denied;
        }
        BookingRecord order = orders.get(orderNo);
        if (order == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResult.fail(40404, "ORDER_NOT_FOUND: 院方预约单不存在"));
        }
        String digits = orderNo.replaceAll("\\D", "");
        String tail = digits.length() >= 3 ? digits.substring(digits.length() - 3) : "001";
        String queueNo = "A" + tail;
        long ahead = orders.entrySet().stream()
                .filter(e -> !e.getValue().cancelled()
                        && e.getValue().visitTime().equals(order.visitTime())
                        && e.getKey().compareTo(orderNo) < 0)
                .count();
        String called = "A" + String.format("%03d", Math.max(0, Integer.parseInt(tail) - (int) ahead));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderNo", orderNo);
        data.put("queueNo", queueNo);
        data.put("pickupCode", queueNo);
        data.put("state", order.cancelled() ? "CANCELLED" : "WAITING");
        data.put("currentCalledNo", called);
        data.put("aheadCount", (int) ahead);
        data.put("estimatedWaitMinutes", (int) ahead * 5);
        data.put("room", order.department() + " 诊区 3 诊室");
        data.put("updatedAt", LocalDateTime.now().format(ISO_DT));
        return ResponseEntity.ok(ApiResult.ok(data));
    }

    private ResponseEntity<ApiResult<?>> verifyAndCheckFault(
            String appKey, String timestamp, String nonce, String signature, String body,
            String faultParam, String faultHeader, HttpServletRequest request) {

        String fault = (faultParam != null && !faultParam.isBlank()) ? faultParam : faultHeader;
        if ("bad_sign".equalsIgnoreCase(fault)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResult.fail(2001, "UNAUTHORIZED: 签名校验失败（故障注入）"));
        }

        if (appKey == null || appKey.isBlank() || !expectedAppKey.equals(appKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResult.fail(2001, "UNAUTHORIZED: AppKey 无效"));
        }
        if (timestamp == null || timestamp.isBlank() || signature == null || signature.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResult.fail(2001, "UNAUTHORIZED: 缺少签名请求头"));
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResult.fail(2001, "UNAUTHORIZED: X-Timestamp 必须为秒级时间戳"));
        }
        if (!HisSignature.timestampAcceptable(ts, Instant.now().getEpochSecond())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResult.fail(2001, "UNAUTHORIZED: 请求时间戳超出允许范围"));
        }
        String path = request.getRequestURI();
        if (!HisSignature.verify(expectedAppSecret, request.getMethod(), path, timestamp, nonce, body, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResult.fail(2001, "UNAUTHORIZED: 签名校验失败"));
        }

        if (fault == null || fault.isBlank()) {
            return null;
        }
        return switch (fault.trim().toLowerCase()) {
            case "slot_full" -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResult.fail(1003, "SLOT_FULL: 该时段号源已满"));
            case "internal" -> ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResult.fail(5000, "INTERNAL_ERROR: 院方系统内部错误"));
            case "timeout" -> {
                if (timeoutDelayMs > 0) {
                    try {
                        Thread.sleep(timeoutDelayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                }
                yield ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                        .body(ApiResult.fail(5000, "GATEWAY_TIMEOUT: 院方接口超时"));
            }
            default -> null;
        };
    }

    private DeptMeta findDepartment(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String trimmed = input.trim();
        for (DeptMeta d : DEPARTMENTS) {
            if (d.name().equals(trimmed) || d.code().equalsIgnoreCase(trimmed) || d.aliases().contains(trimmed)) {
                return d;
            }
        }
        return null;
    }

    private static List<LocalDateTime> buildSlotTimes(int quota, LocalDate date) {
        List<LocalDateTime> times = new ArrayList<>();
        int morning = (quota + 1) / 2;
        int afternoon = quota / 2;
        LocalTime morningStart = LocalTime.of(8, 30);
        for (int i = 0; i < morning; i++) {
            times.add(LocalDateTime.of(date, morningStart.plusMinutes(30L * i)));
        }
        LocalTime afternoonStart = LocalTime.of(14, 0);
        for (int i = 0; i < afternoon; i++) {
            times.add(LocalDateTime.of(date, afternoonStart.plusMinutes(30L * i)));
        }
        return times;
    }

    private static String slotKey(String department, LocalDateTime visitTime) {
        return department + "|" + visitTime.format(ISO_DT);
    }

    private static Map<String, Object> bookingData(String orderNo, String department, LocalDateTime visitTime) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderNo", orderNo);
        data.put("visitTime", visitTime.format(ISO_DT));
        data.put("department", department);
        data.put("status", "CONFIRMED");
        data.put("pickupCode", "A" + orderNo.substring(Math.max(0, orderNo.length() - 3)));
        return data;
    }
}
