package com.zhidao.agent;

import com.zhidao.adapter.HospitalAdapter;
import com.zhidao.agent.contract.AgentEvent;
import com.zhidao.service.HospitalToolClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Scheduler Agent —— 号源查询与预约预览。对照 frontend/server/agents/scheduler.ts。
 *
 * <h3>它补的是哪一段</h3>
 *
 * <p>分诊只回答"该挂哪个科"。用户想真正约上，还得再说一句"帮我挂号"，
 * 而那句话又常常被判成别的意图 —— 真实的导诊产品是「告诉你挂哪个科」
 * 和「给你一个可约的号」连在一起的。AI 迁到 Java 时只搬了意图抽取
 * （{@link SchedulerIntentParser}），查号与出卡这一段整个漏了：
 * 分诊给完科室就结束，页面上再没有预约卡，也没有去挂号的入口。
 *
 * <h3>边界：只预览，不下单</h3>
 *
 * <p>这里只产 {@code booking_preview_card}，<b>下单仍必须由用户点「去挂号」</b>。
 * 挂号是有后果的操作（占号、影响别人），AI 在无确认的情况下替人下单，
 * 出错后无法回滚到"用户没同意"。这条线不松。
 *
 * <h3>为何通过 HospitalToolClient 查号</h3>
 *
 * <p>查号统一走 {@link HospitalToolClient}：默认是进程内实现（直接调
 * BookingService / HospitalAdapterRegistry），配置 {@code zhidao.mcp.transport=stdio}
 * 时切到 MCP stdio 子进程，超时/失败自动降级 inproc。Agent 不再直接依赖
 * 具体业务 Service，也不认识任何一家具体医院。
 */
@Slf4j
@Component
public class SchedulerAgent {

    /** 往后找有号的天数（含今天）—— 对照 TS 的 14 */
    private static final int LOOKAHEAD_DAYS = 14;

    /** 科室候选上限：挂号页是一排按钮，超过四个就换行两次把号源挤出屏幕 */
    private static final int MAX_DEPARTMENT_OPTIONS = 4;

    private static final DateTimeFormatter SLOT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final SchedulerIntentParser parser;
    private final HospitalToolClient tools;

    public SchedulerAgent(SchedulerIntentParser parser, HospitalToolClient tools) {
        this.parser = parser;
        this.tools = tools;
    }

    /**
     * 一次排程查询的结果。
     *
     * @param events  要下发的事件（预约卡 / 时间轴 / 说明条，可能为空）
     * @param preview 有号时的预览载荷；没有就是 null
     */
    public record Result(List<AgentEvent> events, Map<String, Object> preview) {}

    /**
     * 查号源并组装事件。
     *
     * @param text              用户原话（用来抽科室/院区/日期意图）
     * @param knownDepartment   分诊已确定的科室，作为兜底
     * @param departmentOptions 分诊给出的候选科室（只影响挂号页的可切换范围，不参与查号）
     */
    public Result run(String text, String knownDepartment, List<String> departmentOptions) {
        List<AgentEvent> events = new ArrayList<>();
        SchedulerIntentParser.BookingIntent intent = parser.parseBookingIntent(text);

        /*
         * 科室取值顺序：**已知科室优先**，意图解析只补日期与院区。
         *
         * 反过来的话会打架：别名表里"头晕"映射神经内科，用户说"咳嗽头晕"时
         * 分诊给的是呼吸内科（主诉排序不同），而查号按别名走就成了神经内科 ——
         * 科室卡说呼吸内科、预约卡说神经内科，用户不知道该信哪个。
         * 分诊已经定过的结论，这里不再二次判断。
         */
        String department = knownDepartment != null && !knownDepartment.isBlank()
                ? knownDepartment
                : (intent == null ? null : intent.department());

        /* 抽不到科室：问清楚，不猜。瞎猜一个科去查号，会给用户一个他没打算挂的号 */
        if (department == null || department.isBlank()) {
            events.add(AgentEvent.builder().type("clarify")
                    .question("你想挂哪个科？如果不确定，可以先把症状告诉我，我帮你判断该挂哪个科。")
                    .missing(List.of("科室")).build());
            return new Result(events, null);
        }

        List<Map<String, Object>> catalog = loadCatalog();
        if (catalog == null) {
            events.add(AgentEvent.caveat("号源服务暂时连不上。\n"
                    + "可以先告诉我症状，我帮你确认该挂哪个科；或直接到门诊导诊台咨询。"));
            return new Result(events, null);
        }
        String wanted = intent == null ? null : intent.hospitalCode();
        List<Map<String, Object>> hospitals = resolveHospitals(catalog, wanted);

        /*
         * 先确认院区真的开了这个科，再查号。
         *
         * 顺序反了会怎样：分诊说"挂消化内科"，院区没这个科 → 点下去才失败，
         * 体验上等同于系统坏了。而号源查询对未开设的科室返回空，
         * 与"有科但没号"分不开。
         */
        List<Map<String, Object>> candidates = hospitals.stream()
                .filter(h -> offers(h, department)).toList();

        if (candidates.isEmpty()) {
            List<Map<String, Object>> alts = collectAlternatives(catalog, department, "替代科室");
            if (!alts.isEmpty()) {
                events.add(AgentEvent.builder().type("booking_alternatives")
                        .reason("当前院区没有「" + department + "」，可参考以下备选方案（不会自动替你挂号）。")
                        .options(alts).build());
            } else {
                String listed = hospitals.stream()
                        .map(h -> h.get("name") + "（" + String.join("、", departmentsOf(h)) + "）")
                        .reduce((a, b) -> a + "；" + b).orElse("");
                events.add(AgentEvent.caveat("已接入的院区里暂时没有「" + department + "」。\n"
                        + "当前可约科室：" + listed + "。\n换个科室，或直接到门诊导诊台咨询。"));
            }
            return new Result(events, null);
        }

        String wantedDate = intent == null ? null : intent.date();
        List<LocalDate> dates = wantedDate != null
                ? List.of(LocalDate.parse(wantedDate))
                : nextDays(LocalDate.now(), LOOKAHEAD_DAYS);

        /* ---- 逐院区、逐日期找第一个有号的 ---- */
        Found found = null;
        boolean unreachable = false;
        outer:
        for (Map<String, Object> h : candidates) {
            String code = String.valueOf(h.get("code"));
            for (LocalDate date : dates) {
                List<HospitalAdapter.Slot> slots;
                try {
                    slots = querySlots(code, department, date);
                } catch (Exception e) {
                    // 适配器不可用：继续试也没用，如实说，不假装"没号"
                    log.warn("[scheduler] 号源查询失败 code={} type={}", code,
                            e.getClass().getSimpleName());
                    unreachable = true;
                    break outer;
                }
                if (slots != null && !slots.isEmpty()) {
                    found = new Found(slots, code, String.valueOf(h.get("name")), date);
                    break outer;
                }
            }
        }

        if (found == null && unreachable) {
            events.add(AgentEvent.caveat("号源服务暂时连不上。\n"
                    + "可以先告诉我症状，我帮你确认该挂哪个科；或直接到门诊导诊台咨询。"));
            return new Result(events, null);
        }
        if (found == null) {
            List<Map<String, Object>> alts = collectAlternatives(candidates, department, "替代科室");
            if (!alts.isEmpty()) {
                events.add(AgentEvent.builder().type("booking_alternatives")
                        .reason("「" + department + "」在最近两周内没有可预约号源，可参考以下替代科室方案（不会自动替你挂号）。")
                        .options(alts).build());
            } else {
                events.add(AgentEvent.caveat(department
                        + "在最近两周内没有可预约的号源。可以换个科室，或直接到门诊导诊台咨询加号。"));
            }
            return new Result(events, null);
        }

        /* ---- 有号：预约预览卡 + 就诊时间轴 ---- */
        HospitalAdapter.Slot slot = found.slots().get(0);
        String visitTime = slot.visitTime().format(SLOT_FMT);

        Map<String, Object> preview = new LinkedHashMap<>();
        /*
         * preorderId 用「院区+科室+时间」拼一个可读占位 id。
         * 不在预览阶段预占号位 —— 那会让"看一眼"产生副作用。
         */
        preview.put("preorderId", found.code() + ":" + department + ":" + visitTime);
        preview.put("hospitalCode", found.code());
        preview.put("hospital", found.hospital());
        preview.put("department", department);
        preview.put("doctor", slot.doctorName());
        preview.put("slot", visitTime);
        preview.put("holdExpiresAt", "");

        /*
         * 科室候选：当前科室排第一（挂号页默认选第一项，顺序错了等于把首选顶掉），
         * 去重、限四个，并只留下院区真的开设的科 ——
         * 分诊推荐里常混着"门诊导诊台""全科医学科"这类去处，
         * 问诊卡照旧展示，但挂号页给它一个按钮只会让人点进去查不到号。
         */
        List<String> options = normalizeDepartmentOptions(department, departmentOptions, hospitals);
        if (!options.isEmpty()) preview.put("departmentOptions", options);

        events.add(AgentEvent.builder().type("booking_preview_card").preorder(preview).build());

        /* 另一家也开了这个科：提示可以比较。只有一家院区时自然不触发 */
        Found hit = found;
        Map<String, Object> other = candidates.stream()
                .filter(h -> !String.valueOf(h.get("code")).equals(hit.code()))
                .findFirst().orElse(null);
        if (other != null) {
            try {
                List<HospitalAdapter.Slot> otherSlots = querySlots(
                        String.valueOf(other.get("code")), department, found.date());
                if (otherSlots != null && !otherSlots.isEmpty()) {
                    events.add(AgentEvent.caveat(other.get("name") + "同一天也有号（"
                            + otherSlots.size() + " 个时段可选），如需比较可以先看看。"));
                }
            } catch (Exception e) {
                // 别家查不到是正常信息，不打扰用户
                log.debug("[scheduler] 备选院区查询失败 code={}", other.get("code"));
            }
        }

        List<Map<String, Object>> tasks = new ArrayList<>();
        for (SchedulerIntentParser.TimelineTask t : parser.buildTimeline(department, visitTime)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("order", t.order());
            m.put("task", t.task());
            m.put("dependsOn", t.dependsOn());
            m.put("note", t.note());
            tasks.add(m);
        }
        events.add(AgentEvent.builder().type("timeline_card").tasks(tasks).build());

        return new Result(events, preview);
    }

    /* ============================ 内部工具 ============================ */

    private record Found(List<HospitalAdapter.Slot> slots, String code, String hospital, LocalDate date) {}

    /** 读院区目录；工具不可用时返回 null（与“空目录”区分）。 */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> loadCatalog() {
        HospitalToolClient.ToolResult r = tools.callTool("list_hospital_catalog", Map.of());
        if ("error".equals(r.status())) return null;
        if (!(r.data() instanceof List<?> list)) return new ArrayList<>();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) out.add((Map<String, Object>) m);
        }
        return out;
    }

    /** 查某院区科室日期号源；工具不可用时抛异常，由调用方决定是否提示重试。 */
    private List<HospitalAdapter.Slot> querySlots(String hospitalCode, String department, LocalDate date) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("hospitalCode", hospitalCode);
        args.put("department", department);
        args.put("date", date.toString());
        HospitalToolClient.ToolResult r = tools.callTool("list_slots", args);
        if ("error".equals(r.status())) {
            throw new IllegalStateException(r.detail() == null ? r.reason() : r.detail());
        }
        List<HospitalAdapter.Slot> out = new ArrayList<>();
        if (!(r.data() instanceof List<?> list) || list.isEmpty()) return out;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            Object vt = m.get("visitTime");
            if (vt == null) continue;
            LocalDateTime time = parseLocalDateTime(String.valueOf(vt));
            if (time == null) continue;
            String doctorName = m.get("doctorName") == null ? null : String.valueOf(m.get("doctorName"));
            int remaining = m.get("remaining") instanceof Number n ? n.intValue() : 0;
            out.add(new HospitalAdapter.Slot(time, doctorName, remaining));
        }
        return out;
    }

    private static LocalDateTime parseLocalDateTime(String raw) {
        try {
            return raw.length() == 16 ? LocalDateTime.parse(raw + ":00") : LocalDateTime.parse(raw);
        } catch (Exception e) {
            return null;
        }
    }

    /** 收集备选号源（只读预览，不下单）：最多 4 条。 */
    private List<Map<String, Object>> collectAlternatives(List<Map<String, Object>> hospitals,
                                                          String excludeDept, String reason) {
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Map<String, Object> h : hospitals) {
            String code = String.valueOf(h.get("code"));
            String name = String.valueOf(h.get("name"));
            for (String dept : departmentsOf(h)) {
                if (dept.equals(excludeDept)) continue;
                if (!seen.add(code + "|" + dept)) continue;
                try {
                    List<HospitalAdapter.Slot> slots = querySlots(code, dept, LocalDate.now());
                    if (slots == null || slots.isEmpty()) {
                        slots = querySlots(code, dept, LocalDate.now().plusDays(1));
                    }
                    if (slots == null || slots.isEmpty()) continue;
                    HospitalAdapter.Slot slot = slots.get(0);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("hospitalCode", code);
                    m.put("hospital", name);
                    m.put("department", dept);
                    m.put("slot", slot.visitTime().format(SLOT_FMT));
                    m.put("doctor", slot.doctorName());
                    m.put("reason", reason);
                    out.add(m);
                    if (out.size() >= 4) return out;
                } catch (Exception e) {
                    log.debug("[scheduler] 备选查询失败 code={} dept={}", code, dept);
                }
            }
        }
        return out;
    }

    /** 院方目录优先；用户点名了院区就只查它（目录里没有也照查，可能是新接入还没刷新） */
    private List<Map<String, Object>> resolveHospitals(List<Map<String, Object>> catalog, String preferred) {
        if (preferred == null || preferred.isBlank()) return catalog;
        for (Map<String, Object> h : catalog) {
            if (preferred.equals(String.valueOf(h.get("code")))) return List.of(h);
        }
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("code", preferred);
        fallback.put("name", preferred);
        fallback.put("departments", List.of());
        return List.of(fallback);
    }

    /** 院方没说开设哪些科室时（空集合）不做筛选 —— 宁可放过，不可误杀 */
    private boolean offers(Map<String, Object> hospital, String department) {
        List<String> deps = departmentsOf(hospital);
        return deps.isEmpty() || deps.contains(department);
    }

    @SuppressWarnings("unchecked")
    private List<String> departmentsOf(Map<String, Object> hospital) {
        Object v = hospital.get("departments");
        return v instanceof List<?> list ? (List<String>) list : List.of();
    }

    private List<String> normalizeDepartmentOptions(String current, List<String> options,
                                                    List<Map<String, Object>> hospitals) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        List<String> raw = new ArrayList<>();
        raw.add(current);
        if (options != null) raw.addAll(options);
        for (String name : raw) {
            if (name == null || name.isBlank()) continue;
            String trimmed = name.trim();
            if (!seen.add(trimmed)) continue;
            if (hospitals.stream().noneMatch(h -> offers(h, trimmed))) continue;
            out.add(trimmed);
            if (out.size() >= MAX_DEPARTMENT_OPTIONS) break;
        }
        return out;
    }

    /** 往后若干天（含今天）—— 构造 LocalDate 而不是解析字符串，避免时区偏移 */
    private List<LocalDate> nextDays(LocalDate from, int count) {
        List<LocalDate> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) out.add(from.plusDays(i));
        return out;
    }
}
