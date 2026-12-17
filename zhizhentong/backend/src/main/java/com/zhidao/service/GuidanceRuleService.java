package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.agent.rules.GuidanceRuleDefaults;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.GuidanceRuleRequest;
import com.zhidao.entity.GuidanceRule;
import com.zhidao.mapper.GuidanceRuleMapper;
import com.zhidao.vo.GuidanceRuleView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 导诊规则配置服务（管理端 CRUD）+ 运行时规则快照。
 *
 * <p>职责分两块：
 * <ol>
 *   <li><b>运行时快照</b>：启动后从 guidance_rule 表加载启用的规则，编译成
 *       {@link Snapshot} 供 {@code RedFlagRule}、{@code TriageAgent}、
 *       {@code ReviewerAgent} 使用；管理端新增/修改/删除/刷新规则后立即重建快照，
 *       不需要重启服务。若表为空或加载失败，Agent 层回退到代码内默认规则。</li>
 *   <li><b>管理端维护</b>：分页查询、新增、修改、逻辑删除；保存前校验规则类型、
 *       正则语法（逐行 Pattern.compile）、各类型必填字段与编码唯一性。</li>
 * </ol>
 *
 * <p>首次启动且表为空时，把 {@link GuidanceRuleDefaults} 中的默认规则写入数据库，
 * 保证管理端能看到并可修改与旧版行为完全一致的红线/分诊/安全规则。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GuidanceRuleService {

    private static final Set<String> RULE_TYPES = Set.of(
            GuidanceRule.TYPE_RED_FLAG, GuidanceRule.TYPE_DEPARTMENT, GuidanceRule.TYPE_SAFETY);
    private static final Set<String> SAFETY_ACTIONS = Set.of(
            GuidanceRule.ACTION_REWRITTEN, GuidanceRule.ACTION_BLOCKED,
            GuidanceRule.ACTION_REMOVED, GuidanceRule.ACTION_FLAGGED);
    private static final Pattern CODE_PATTERN = Pattern.compile("[A-Z0-9_]{2,40}");
    private static final Pattern DEPT_SPLITTER = Pattern.compile("[,，、]");
    private static final long MAX_PAGE_SIZE = 100;

    /**
     * 急症红线运行时规则：命中任一 pattern 即短路，使用 guidance 输出急救指引。
     */
    public record RedRule(String code, String name, List<Pattern> patterns, String guidance) {
    }

    /** 分诊科室运行时规则：命中 keywords 后推荐 departments 并附 reason。 */
    public record DeptRule(String code, String name, Pattern keywords,
                           List<String> departments, String reason) {
    }

    /** 安全审查运行时规则：命中 pattern 后按 action 改写/拦截/删除/标记。 */
    public record SafetyRule(String code, String name, Pattern pattern,
                             String action, String detail, String replacement) {
    }

    /**
     * 一次加载得到的不可变规则快照；Agent 只读它，不直接查库。
     */
    public record Snapshot(List<RedRule> redFlags, List<DeptRule> departmentRules,
                           List<SafetyRule> safetyRules) {
        public static Snapshot empty() {
            return new Snapshot(List.of(), List.of(), List.of());
        }
    }

    private final GuidanceRuleMapper ruleMapper;

    private volatile Snapshot snapshot;

    /**
     * 应用启动完成后初始化：表为空先灌默认规则，再加载运行时快照。
     * 失败只记日志，不阻断启动；Agent 会回退到代码默认规则。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        try {
            seedDefaultsIfEmpty();
            refresh();
        } catch (Exception e) {
            log.warn("[导诊规则] 启动初始化失败，Agent 将使用代码默认规则: {}", e.getMessage());
        }
    }

    /**
     * 获取当前规则快照；第一次访问时懒加载，避免某些提前初始化的组件读不到规则。
     */
    public Snapshot snapshot() {
        Snapshot s = snapshot;
        if (s != null) {
            return s;
        }
        synchronized (this) {
            if (snapshot == null) {
                try {
                    refresh();
                } catch (Exception e) {
                    log.warn("[导诊规则] 加载规则失败，暂用空快照: {}", e.getMessage());
                    snapshot = Snapshot.empty();
                }
            }
            return snapshot;
        }
    }

    /**
     * 从数据库重建运行时规则快照。
     *
     * <p>只加载 {@code enabled=1} 且未逻辑删除的规则，按 sort_order、id 升序；
     * 某条规则正则非法时跳过该条并记 warning（管理端保存时已校验，这里兜底脏数据）。
     */
    public synchronized void refresh() {
        List<GuidanceRule> rows = ruleMapper.selectList(new LambdaQueryWrapper<GuidanceRule>()
                .eq(GuidanceRule::getEnabled, true)
                .orderByAsc(GuidanceRule::getSortOrder)
                .orderByAsc(GuidanceRule::getId));

        List<RedRule> redFlags = new ArrayList<>();
        List<DeptRule> departments = new ArrayList<>();
        List<SafetyRule> safetyRules = new ArrayList<>();
        for (GuidanceRule r : rows) {
            try {
                String type = r.getRuleType() == null
                        ? "" : r.getRuleType().trim().toUpperCase(Locale.ROOT);
                switch (type) {
                    case GuidanceRule.TYPE_RED_FLAG -> {
                        List<Pattern> patterns = compileLines(r.getPattern());
                        if (!patterns.isEmpty()) {
                            redFlags.add(new RedRule(r.getCode(), r.getName(), patterns, r.getContent()));
                        }
                    }
                    case GuidanceRule.TYPE_DEPARTMENT -> {
                        if (!StringUtils.hasText(r.getPattern())) continue;
                        Pattern keyword = Pattern.compile(r.getPattern().trim());
                        List<String> depts = splitDepartments(r.getDepartments());
                        if (!depts.isEmpty()) {
                            departments.add(new DeptRule(r.getCode(), r.getName(), keyword, depts, r.getContent()));
                        }
                    }
                    case GuidanceRule.TYPE_SAFETY -> {
                        if (!StringUtils.hasText(r.getPattern())) continue;
                        Pattern p = Pattern.compile(r.getPattern().trim());
                        safetyRules.add(new SafetyRule(r.getCode(), r.getName(), p,
                                r.getAction(), r.getContent(), r.getReplacement()));
                    }
                    default -> log.warn("[导诊规则] 未知类型，跳过 id={} type={}", r.getId(), r.getRuleType());
                }
            } catch (PatternSyntaxException e) {
                log.warn("[导诊规则] 正则非法，跳过 id={} code={}: {}", r.getId(), r.getCode(), e.getDescription());
            }
        }
        snapshot = new Snapshot(List.copyOf(redFlags), List.copyOf(departments), List.copyOf(safetyRules));
        log.info("[导诊规则] 已加载规则：红线 {} 条，分诊 {} 条，安全 {} 条",
                redFlags.size(), departments.size(), safetyRules.size());
    }

    /** 返回当前快照各类规则数量，供管理端刷新/展示 */
    public Map<String, Object> counts() {
        Snapshot s = snapshot();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("redFlags", s.redFlags().size());
        out.put("departmentRules", s.departmentRules().size());
        out.put("safetyRules", s.safetyRules().size());
        return out;
    }

    /* ============================ 管理端 CRUD ============================ */

    /**
     * 分页查询规则，支持按规则类型与关键词筛选。
     *
     * @param ruleType 可选：RED_FLAG / DEPARTMENT / SAFETY
     * @param keyword  可选：匹配编码、名称或说明
     * @param page     页码，至少 1
     * @param size     每页条数，收敛到 1..100
     * @return 按 sortOrder、id 升序的规则分页视图
     */
    public PageResult<GuidanceRuleView> page(String ruleType, String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<GuidanceRule> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(ruleType)) {
            qw.eq(GuidanceRule::getRuleType, normalizeRuleType(ruleType));
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            qw.and(w -> w.like(GuidanceRule::getCode, kw)
                    .or().like(GuidanceRule::getName, kw)
                    .or().like(GuidanceRule::getContent, kw));
        }
        qw.orderByAsc(GuidanceRule::getSortOrder).orderByAsc(GuidanceRule::getId);

        Page<GuidanceRule> result = ruleMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<GuidanceRuleView> records = result.getRecords().stream().map(this::toView).toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 新增一条规则。编码在同类型内（未删除记录）必须唯一；保存后立即刷新运行时快照。
     *
     * @param req 规则请求（Controller 已完成基础 @Valid 校验）
     * @return 新规则 id
     * @throws BizException 40000 字段/正则不合法；40900 同类型编码重复
     */
    @Transactional
    public long create(GuidanceRuleRequest req) {
        GuidanceRule rule = new GuidanceRule();
        rule.setRuleType(normalizeRuleType(req.ruleType()));
        rule.setCode(normalizeCode(req.code()));
        applyFields(rule, req);
        ensureCodeUnique(rule.getRuleType(), rule.getCode(), null);
        ruleMapper.insert(rule);
        refresh();
        log.info("[导诊规则] 新增 id={} type={} code={}", rule.getId(), rule.getRuleType(), rule.getCode());
        return rule.getId();
    }

    /**
     * 修改一条规则。规则编码创建后不可修改（请求体 code 仅做格式校验并保留原值），
     * 其他字段整体替换；保存后立即刷新运行时快照。
     *
     * @param id  规则主键
     * @param req 规则请求
     * @throws BizException 40400 规则不存在；40000 字段/正则不合法
     */
    @Transactional
    public void update(long id, GuidanceRuleRequest req) {
        GuidanceRule rule = requireRule(id);
        // 编码不可改：保留原编码，避免运行时规则 code 与历史审计/前端引用失配
        normalizeCode(req.code());
        applyFields(rule, req);
        ruleMapper.updateById(rule);
        refresh();
        log.info("[导诊规则] 修改 id={} type={} code={}", id, rule.getRuleType(), rule.getCode());
    }

    /**
     * 逻辑删除一条规则并刷新运行时快照。
     *
     * @param id 规则主键
     * @throws BizException 40400 规则不存在
     */
    @Transactional
    public void delete(long id) {
        requireRule(id);
        ruleMapper.deleteById(id);
        refresh();
        log.info("[导诊规则] 删除 id={}", id);
    }

    /* ============================ 内部 ============================ */

    /** 首次启动时表为空则写入默认规则（只执行一次，已有数据不覆盖） */
    private void seedDefaultsIfEmpty() {
        Long count = ruleMapper.selectCount(null);
        if (count != null && count > 0) {
            return;
        }
        int order = 10;
        for (GuidanceRuleDefaults.RedFlagDef d : GuidanceRuleDefaults.RED_FLAGS) {
            GuidanceRule r = new GuidanceRule();
            r.setRuleType(GuidanceRule.TYPE_RED_FLAG);
            r.setCode(d.code());
            r.setName(d.name());
            r.setPattern(String.join("\n", d.patterns()));
            r.setContent(d.guidance());
            r.setEnabled(true);
            r.setSortOrder(order);
            ruleMapper.insert(r);
            order += 10;
        }
        order = 100;
        for (GuidanceRuleDefaults.DeptDef d : GuidanceRuleDefaults.DEPARTMENTS) {
            GuidanceRule r = new GuidanceRule();
            r.setRuleType(GuidanceRule.TYPE_DEPARTMENT);
            r.setCode(d.code());
            r.setName(d.name());
            r.setPattern(d.pattern());
            r.setDepartments(String.join(",", d.departments()));
            r.setContent(d.reason());
            r.setEnabled(true);
            r.setSortOrder(order);
            ruleMapper.insert(r);
            order += 10;
        }
        order = 200;
        for (GuidanceRuleDefaults.SafetyDef d : GuidanceRuleDefaults.SAFETY) {
            GuidanceRule r = new GuidanceRule();
            r.setRuleType(GuidanceRule.TYPE_SAFETY);
            r.setCode(d.code());
            r.setName(d.name());
            r.setPattern(d.pattern());
            r.setAction(d.action());
            r.setReplacement(d.replacement());
            r.setContent(d.detail());
            r.setEnabled(true);
            r.setSortOrder(order);
            ruleMapper.insert(r);
            order += 10;
        }
        log.info("[导诊规则] 首次启动已写入默认规则：红线 {} 条，分诊 {} 条，安全 {} 条",
                GuidanceRuleDefaults.RED_FLAGS.size(),
                GuidanceRuleDefaults.DEPARTMENTS.size(),
                GuidanceRuleDefaults.SAFETY.size());
    }

    /** 把请求字段校验并写入实体（新增/修改共用） */
    private void applyFields(GuidanceRule rule, GuidanceRuleRequest req) {
        String type = normalizeRuleType(req.ruleType());
        rule.setRuleType(type);
        rule.setName(requireName(req.name()));
        List<String> lines = validatePattern(req.pattern());
        rule.setPattern(String.join("\n", lines));
        rule.setEnabled(req.enabled() == null ? (rule.getEnabled() == null ? Boolean.TRUE : rule.getEnabled()) : req.enabled());
        rule.setSortOrder(req.sortOrder() == null ? (rule.getSortOrder() == null ? 0 : rule.getSortOrder()) : req.sortOrder());

        switch (type) {
            case GuidanceRule.TYPE_RED_FLAG -> {
                rule.setContent(requireText(req.content(), "急症红线必须填写急救指引", 2000));
                rule.setDepartments(null);
                rule.setAction(null);
                rule.setReplacement(null);
            }
            case GuidanceRule.TYPE_DEPARTMENT -> {
                String depts = normalizeDepartments(req.departments());
                if (depts == null) {
                    throw new BizException(40000, "分诊科室规则必须填写推荐科室（逗号分隔）");
                }
                rule.setDepartments(depts);
                rule.setContent(requireText(req.content(), "分诊科室规则必须填写推荐理由", 2000));
                rule.setAction(null);
                rule.setReplacement(null);
            }
            case GuidanceRule.TYPE_SAFETY -> {
                String action = req.action() == null ? "" : req.action().trim().toLowerCase(Locale.ROOT);
                if (!SAFETY_ACTIONS.contains(action)) {
                    throw new BizException(40000, "安全审查动作只能是 rewritten / blocked / removed / flagged");
                }
                rule.setAction(action);
                rule.setContent(requireText(req.content(), "安全审查规则必须填写问题说明", 2000));
                String replacement = trimToNull(req.replacement());
                if (GuidanceRule.ACTION_REWRITTEN.equals(action) && replacement == null) {
                    throw new BizException(40000, "rewritten 动作必须填写改写文案");
                }
                if (replacement != null && replacement.length() > 1000) {
                    throw new BizException(40000, "改写文案最长 1000 位");
                }
                rule.setReplacement(replacement);
                rule.setDepartments(null);
            }
            default -> throw new BizException(40000, "不支持的规则类型");
        }
    }

    private GuidanceRule requireRule(long id) {
        GuidanceRule r = ruleMapper.selectById(id);
        if (r == null) {
            throw new BizException(40400, "导诊规则不存在");
        }
        return r;
    }

    private void ensureCodeUnique(String ruleType, String code, Long excludeId) {
        Long exists = ruleMapper.selectCount(new LambdaQueryWrapper<GuidanceRule>()
                .eq(GuidanceRule::getRuleType, ruleType)
                .eq(GuidanceRule::getCode, code)
                .ne(excludeId != null, GuidanceRule::getId, excludeId));
        if (exists != null && exists > 0) {
            throw new BizException(40900, "同类型下规则编码已存在");
        }
    }

    private String normalizeRuleType(String raw) {
        String type = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!RULE_TYPES.contains(type)) {
            throw new BizException(40000, "规则类型只能是 RED_FLAG / DEPARTMENT / SAFETY");
        }
        return type;
    }

    private String normalizeCode(String raw) {
        String code = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw new BizException(40000, "规则编码只能是 2-40 位字母、数字或下划线");
        }
        return code;
    }

    private String requireName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new BizException(40000, "规则名称不能为空");
        }
        if (name.length() > 128) {
            throw new BizException(40000, "规则名称最长 128 位");
        }
        return name;
    }

    /** 逐行校验并编译正则，返回规范化后的行列表；任意一行非法返回 40000 */
    private List<String> validatePattern(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            throw new BizException(40000, "匹配正则不能为空");
        }
        List<String> lines = new ArrayList<>();
        String[] arr = text.split("\\r?\\n");
        for (int i = 0; i < arr.length; i++) {
            String line = arr[i].trim();
            if (line.isEmpty()) continue;
            try {
                Pattern.compile(line);
            } catch (PatternSyntaxException e) {
                throw new BizException(40000, "第 " + (i + 1) + " 行正则不合法：" + e.getDescription());
            }
            lines.add(line);
        }
        if (lines.isEmpty()) {
            throw new BizException(40000, "匹配正则不能为空");
        }
        return lines;
    }

    /** 编译换行分隔的正则（运行时加载用；非法行跳过由调用方处理） */
    private List<Pattern> compileLines(String raw) {
        List<Pattern> out = new ArrayList<>();
        if (raw == null) return out;
        for (String line : raw.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            out.add(Pattern.compile(t));
        }
        return out;
    }

    private String normalizeDepartments(String raw) {
        List<String> depts = splitDepartments(raw);
        return depts.isEmpty() ? null : String.join(",", depts);
    }

    private List<String> splitDepartments(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        return Arrays.stream(DEPT_SPLITTER.split(raw))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    private String requireText(String raw, String message, int maxLength) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            throw new BizException(40000, message);
        }
        if (text.length() > maxLength) {
            throw new BizException(40000, "内容过长（最长 " + maxLength + " 字）");
        }
        return text;
    }

    private String trimToNull(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        return t.isEmpty() ? null : t;
    }

    private GuidanceRuleView toView(GuidanceRule r) {
        return new GuidanceRuleView(
                r.getId(), r.getRuleType(), r.getCode(), r.getName(), r.getPattern(),
                r.getDepartments(), r.getAction(), r.getReplacement(), r.getContent(),
                r.getEnabled(), r.getSortOrder(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
