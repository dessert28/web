package com.zhidao.agent;

import com.zhidao.agent.contract.AgentEvent;
import com.zhidao.agent.contract.AgentOutput;
import com.zhidao.agent.contract.RedFlag;
import com.zhidao.agent.contract.TriagePayload;
import com.zhidao.agent.rules.RedFlagRule;
import com.zhidao.service.GuidanceRuleService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

/**
 * Triage Agent —— 对照 frontend/server/agents/triage.ts 的规则逻辑。
 *
 * <p>四条硬约束：① 红线短路二次确认 ② 最多追问 3 轮 ③ 低置信给 Top3+兜底
 * ④ LLM 失败走关键词规则表，绝不返回空科室。
 *
 * <p>槽位提取、科室规则、置信度、追问话术全部是确定性规则，逐字对齐 TS 版。
 * 可选 LLM 分析通过 analyzeFn 注入（无 Key 时为 null → 纯规则路径）。
 */
@Slf4j
@Component
public class TriageAgent {

    /**
     * 最多追问轮次。
     *
     * <p>原本是 3（对齐 TS 版）。真机验证发现一个问题后改成 2：模型不可用时
     * （本机网络需要代理、请求超时降级）"最近老是头晕 → 问时长 → 答'好几个小时了'
     * → 还问时长"会连问三次同一句话，用户完全卡住。现在第二轮问完就出建议，
     * 配合下面"已有值不再追问"的过滤，保证同一个问题最多问两次。
     */
    private static final int MAX_CLARIFY_ROUNDS = 2;
    private static final double MIN_CONFIDENCE = 0.5;

    private static final List<String> SLOT_KEYS = List.of("部位", "时长", "性质", "诱因", "伴随");
    private static final List<String> REQUIRED_SLOTS = List.of("部位", "时长");
    private static final List<String> FALLBACK_DEPARTMENTS = List.of("全科医学科", "门诊导诊台");

    /** 槽位提取正则表 —— 对照 SLOT_PATTERNS */
    private static final Map<String, List<Pattern>> SLOT_PATTERNS = new LinkedHashMap<>();
    static {
        SLOT_PATTERNS.put("部位", List.of(
                Pattern.compile("(头|额头|太阳穴|后脑|头顶|颈|脖子)"),
                Pattern.compile("(胸|心口|乳房)"),
                Pattern.compile("(腹|肚子|胃|上腹|下腹|肚脐)"),
                Pattern.compile("(腰|背|肩|颈椎)"),
                Pattern.compile("(手|脚|手指|脚趾|关节|膝盖|腿|胳膊|臂)"),
                Pattern.compile("(牙|口腔|咽喉|嗓子|耳朵|鼻子|眼睛|眼)"),
                Pattern.compile("(皮肤|全身)")));
        SLOT_PATTERNS.put("时长", List.of(
                /*
                 * 中文里"时长"的表达远比数字+单位复杂，真机验证时最典型的一句
                 * "好几个小时了"原来的两条正则都匹配不上（"几"后面跟的是"个"，
                 * 而第一组要求数字紧跟单位）→ 判成没说时长 → 反复追问同一句。
                 *
                 * 这里放开三处：① "个/多"这类量词插词 ② 钟头/礼拜这类口语单位
                 * ③ "几/数/半/两"这类约数。宁可抽得宽一点，也不能把用户答过的
                 * 话当没听到。
                 */
                Pattern.compile("(\\d+|[一二两三四五六七八九十半几数]+)\\s*个?\\s*多?\\s*"
                        + "(分钟|小时|钟头|天|日|周|星期|礼拜|个?月|年)"),
                Pattern.compile("(昨天|前天|今天|早上|晚上|刚才|半天|一会儿|几下|持续|最近|一直|几天)")));
        SLOT_PATTERNS.put("性质", List.of(
                Pattern.compile("(疼|痛|酸|胀|麻|痒|烧灼|刺痛|钝痛|绞痛|隐痛|剧痛|闷|堵)"),
                Pattern.compile("(咳嗽|发热|发烧|呕吐|腹泻|便秘|头晕|乏力|失眠|心慌|气短)")));
        SLOT_PATTERNS.put("诱因", List.of(
                Pattern.compile("(吃|喝|活动|运动|劳累|受凉|熬夜|情绪|按压|空腹|饭后)")));
        SLOT_PATTERNS.put("伴随", List.of(
                Pattern.compile("(伴|还有|同时|另外|加上).{0,12}(发热|呕吐|腹泻|头痛|乏力|出汗|恶心)")));
    }

    private static final Pattern SELF_LOCATED = Pattern.compile(
            "咳嗽|咳痰|黄痰|白痰|气喘|哮喘|气短|呼吸困难|流涕|鼻塞|咽痛|喉咙痛|耳鸣|视力|尿频|尿急|尿痛|月经|痛经|白带|皮疹|瘙痒|腹泻|拉肚子|便秘|反酸|烧心|心慌|心悸|胸闷");
    private static final Pattern LAB_INDICATOR = Pattern.compile(
            "血糖|血脂|胆固醇|甘油三酯|低密度脂蛋白|转氨酶|肌酐|尿酸|糖化血红蛋白|甲功|甲状腺功能|白细胞|血红蛋白|血常规|尿常规|指标|化验|体检报告|检查结果|报告单");
    private static final Pattern BODY_COMPLAINT = Pattern.compile(
            "疼|痛|闷|不舒服|难受|乏力|头晕|恶心|呕吐|发热|发烧|咳|喘|麻|肿|痒");
    private static final Pattern VAGUE_TIME = Pattern.compile(
            "^(最近|一直|这几天|前几天|平时|偶尔|有时|时不时|老是|总是)$");

    /** 追问话术 —— 逐字对齐 QUESTIONS */
    private static final Map<String, String> QUESTIONS = new LinkedHashMap<>();
    /**
     * 用户"答不上来"时的简化问法 —— 二选一，比原来的开放式问题好答。
     *
     * <p>真机对话：问"多久了"→ 答"不知道欸"。原来的逻辑把"最近"当成已答，
     * 于是直接给结论；用户看到的是"我问了句不知道，你就开始下结论"。
     * 追问的礼貌是：把问题变简单，而不是放弃，也不是把同一句再念一遍。
     */
    private static final Map<String, String> SIMPLE_QUESTIONS = new LinkedHashMap<>();
    static {
        SIMPLE_QUESTIONS.put("时长", "没关系，估个大概就行：是今天才开始的，还是已经好几天了？");
        SIMPLE_QUESTIONS.put("部位", "没关系，说个大概位置就行：是上边、中间，还是下边？");
        SIMPLE_QUESTIONS.put("性质", "不用说得太准：是疼、是胀，还是别的不舒服？");
        SIMPLE_QUESTIONS.put("诱因", "想不起来也没关系：是活动之后明显，还是休息时也这样？");
        SIMPLE_QUESTIONS.put("伴随", "没关系，就看看有没有：有没有发热、恶心或者出汗？");
    }

    /**
     * "不知道欸""真说不好" —— 这类回答不是拒绝，是真的估不出来。
     *
     * <p>允许前缀（也/真/确实）与句尾语气词（欸/呀/啦）：「不知道欸」「真说不好」
     * 都是真实说法，卡死成整串精确匹配会把它们漏掉，然后被当成"没回答"。
     */
    private static final Pattern UNCERTAIN = Pattern.compile(
            "^(也|真|确实|反正|这个|那|就是)?\\s*"
                    + "(不知道|不清楚|说不清|说不好|不好说|记不清|记不住|忘了|没注意|没留意"
                    + "|大概吧|可能吧|随便|都行|无所谓|看情况|嗯+|啊+|哦+)"
                    + "(欸|诶|呀|啊|吧|呢|唉|哦|了|的|啦|嘛)*[。，.…!！?？~～\\s]*$");

    public boolean isUncertain(String text) {
        return text != null && UNCERTAIN.matcher(text.trim()).matches();
    }

    /** 答不上来时的简化追问 */
    public String simpleQuestion(List<String> missing) {
        if (missing == null || missing.isEmpty()) return "";
        return SIMPLE_QUESTIONS.getOrDefault(missing.get(0), QUESTIONS.get(missing.get(0)));
    }

    private static final Map<String, List<String>> CLARIFY_OPTIONS = new LinkedHashMap<>();
    static {
        CLARIFY_OPTIONS.put("时长", List.of("今天刚出现", "2-3 天了", "1 周左右", "超过 1 个月"));
        CLARIFY_OPTIONS.put("部位", List.of("头部", "胸口", "上腹部", "下腹部", "腰背关节", "咽喉呼吸道"));
        CLARIFY_OPTIONS.put("性质", List.of("隐隐作痛", "胀痛/闷痛", "刺痛/绞痛", "发麻/酸胀"));
        CLARIFY_OPTIONS.put("诱因", List.of("饭后加重", "活动后加重", "受凉后出现", "没有明显诱因"));
        CLARIFY_OPTIONS.put("伴随", List.of("伴发热", "伴恶心呕吐", "伴乏力头晕", "没有其他不适"));
    }

    public List<String> buildClarifyOptions(List<String> missing) {
        if (missing == null || missing.isEmpty()) return List.of();
        return CLARIFY_OPTIONS.getOrDefault(missing.get(0), List.of());
    }

    static {
        QUESTIONS.put("部位", "具体是哪个位置不舒服？比如额头、胸口、肚子左边？");
        QUESTIONS.put("时长", "这个情况大概多久了？几个小时，还是好几天了？");
        QUESTIONS.put("性质", "是怎么个难受法？针扎一样疼、闷闷地胀，还是酸麻？");
        QUESTIONS.put("诱因", "有没有什么情况下会加重或缓解？比如吃完饭、活动后？");
        QUESTIONS.put("伴随", "除了这个，还有别的不舒服吗？比如发热、恶心、乏力？");
    }

    /** 科室规则表 —— 对照 DEPT_RULES */
    private record DeptRule(Pattern keywords, List<String> departments, String reason) {}
    private static final List<DeptRule> DEPT_RULES = List.of(
            new DeptRule(Pattern.compile("胸.{0,2}(痛|闷|疼|紧|压)|心慌|心悸|心跳快|血压高"), List.of("心血管内科"), "症状指向心血管系统"),
            new DeptRule(Pattern.compile("咳|嗽|痰|喘|呼吸困难|气短|气促|肺"), List.of("呼吸内科"), "症状指向呼吸系统"),
            new DeptRule(Pattern.compile("胃|腹|肚子|肚脐|恶心|呕吐|腹泻|拉肚子|便秘|消化|反酸"), List.of("消化内科"), "症状指向消化系统"),
            new DeptRule(Pattern.compile("头.{0,2}(晕|痛|疼|胀|沉)|失眠|手麻|抽搐|记忆|偏头痛"), List.of("神经内科"), "症状指向神经系统"),
            new DeptRule(Pattern.compile("血糖|糖尿|口渴|多尿|甲状腺|体重下降|甲亢|甲减"), List.of("内分泌科"), "症状指向内分泌代谢"),
            new DeptRule(Pattern.compile("关节|腰|颈|肩|膝|骨|扭伤|颈椎|腰椎"), List.of("骨科"), "症状指向骨关节"),
            new DeptRule(Pattern.compile("皮肤|疹|痒|斑|过敏|起疙瘩"), List.of("皮肤科"), "症状指向皮肤"),
            new DeptRule(Pattern.compile("尿|肾|排尿|水肿|尿频|尿急"), List.of("肾内科"), "症状指向泌尿系统"),
            new DeptRule(Pattern.compile("月经|白带|妇科|怀孕|痛经"), List.of("妇科"), "症状指向妇科"),
            new DeptRule(Pattern.compile("牙|口腔|牙龈|蛀牙"), List.of("口腔科"), "症状指向口腔"),
            new DeptRule(Pattern.compile("眼|视力|看不清|模糊|流泪"), List.of("眼科"), "症状指向眼科"),
            new DeptRule(Pattern.compile("嗓子|咽喉|喉咙|耳朵|鼻|耳鸣|流鼻涕"), List.of("耳鼻咽喉科"), "症状指向耳鼻咽喉")
    );

    private final RedFlagRule redFlagRule;

    /** 管理端配置的规则服务（可选）；单元测试直接 new 时为 null，回退静态 DEPT_RULES */
    private GuidanceRuleService guidanceRuleService;

    @Autowired(required = false)
    public void setGuidanceRuleService(GuidanceRuleService guidanceRuleService) {
        this.guidanceRuleService = guidanceRuleService;
    }

    public TriageAgent(RedFlagRule redFlagRule) {
        this.redFlagRule = redFlagRule;
    }

    /** 当前生效的科室规则：优先读取管理端数据库快照，空则回退代码默认 */
    private List<DeptRule> effectiveDeptRules() {
        if (guidanceRuleService != null) {
            List<GuidanceRuleService.DeptRule> configured =
                    guidanceRuleService.snapshot().departmentRules();
            if (!configured.isEmpty()) {
                return configured.stream()
                        .map(r -> new DeptRule(r.keywords(), r.departments(), r.reason()))
                        .toList();
            }
        }
        return DEPT_RULES;
    }

    /** 槽位提取 —— 对照 extractSlots */
    public Map<String, String> extractSlots(String text) {
        Map<String, String> slots = new LinkedHashMap<>();
        for (String key : SLOT_KEYS) {
            for (Pattern p : SLOT_PATTERNS.get(key)) {
                java.util.regex.Matcher m = p.matcher(text);
                if (m.find()) { slots.put(key, m.group()); break; }
            }
        }
        return slots;
    }

    /** 合并多轮槽位，后到的非空值覆盖先前的 */
    public Map<String, String> mergeSlots(Map<String, String> base, Map<String, String> next) {
        Map<String, String> out = new LinkedHashMap<>(base);
        for (Map.Entry<String, String> e : next.entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty()) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    /** 还缺哪些最小必要槽位 —— 对照 missingSlots */
    public List<String> missingSlots(Map<String, String> slots, String text) {
        String nature = slots.getOrDefault("性质", "");
        String hay = text + " " + nature;
        boolean locationImplied = SELF_LOCATED.matcher(hay).find();
        boolean isLabQuery = LAB_INDICATOR.matcher(hay).find() && !BODY_COMPLAINT.matcher(hay).find();

        List<String> missing = new ArrayList<>();
        for (String k : REQUIRED_SLOTS) {
            if (k.equals("部位") && locationImplied) continue;
            if (k.equals("部位") && isLabQuery) continue;
            if (k.equals("时长") && isLabQuery) continue;
            String v = slots.get(k);
            if (v == null || v.isEmpty()) { missing.add(k); continue; }
            if (k.equals("时长") && VAGUE_TIME.matcher(v).matches()) { missing.add(k); continue; }
        }
        return missing;
    }

    /** 追问话术 —— 对照 buildQuestion，一次最多问两个 */
    public String buildQuestion(List<String> missing) {
        return buildQuestion(missing, Map.of());
    }

    /**
     * 带上已采集槽位的追问 —— 让话术不像复读机。
     *
     * <p>原来无论用户说什么，问时长永远是"这个情况大概多久了？"。
     * 真机对话里连问三次同一句，用户直接认为系统没在听。
     * 知道症状是"头晕"时改说「头晕」大概多久了？成本为零，
     * 但能让人确定自己刚才那句被读到了。
     */
    public String buildQuestion(List<String> missing, Map<String, String> slots) {
        if (missing.isEmpty()) return "";
        String nature = slots == null ? "" : slots.getOrDefault("性质", "");
        if (nature == null) nature = "";
        nature = nature.trim();
        List<String> ask = new ArrayList<>();
        for (String k : missing.subList(0, Math.min(2, missing.size()))) {
            String q = QUESTIONS.get(k);
            if (!nature.isEmpty() && !nature.equals(q)) {
                if (k.equals("时长")) q = "「" + nature + "」大概多久了？几个小时，还是好几天了？";
                else if (k.equals("部位")) q = "「" + nature + "」具体在哪个位置？比如额头、胸口、肚子左边？";
            }
            ask.add(q);
        }
        return String.join("\n", ask);
    }

    /** 科室规则推断 —— 对照 guessDepartments */
    public List<TriagePayload.Department> guessDepartments(Map<String, String> slots, String text) {
        StringBuilder hay = new StringBuilder(text);
        for (String v : slots.values()) {
            if (v != null && !v.isEmpty()) hay.append(' ').append(v);
        }
        String h = hay.toString();
        List<TriagePayload.Department> hits = new ArrayList<>();
        for (DeptRule rule : effectiveDeptRules()) {
            if (rule.keywords().matcher(h).find()) {
                for (String name : rule.departments()) {
                    if (hits.stream().noneMatch(d -> d.getName().equals(name))) {
                        hits.add(TriagePayload.Department.builder()
                                .name(name).confidence(0.72).reason(rule.reason()).build());
                    }
                }
            }
        }
        if (hits.isEmpty()) {
            List<TriagePayload.Department> fb = new ArrayList<>();
            for (String name : FALLBACK_DEPARTMENTS) {
                fb.add(TriagePayload.Department.builder().name(name).confidence(0.4)
                        .reason("症状描述尚不足以明确指向某个专科，建议先到全科或导诊台评估").build());
            }
            return fb;
        }
        return new ArrayList<>(hits.subList(0, Math.min(3, hits.size())));
    }

    /** 置信度公式 —— 对照 computeConfidence：槽位0.5+科室0.3+描述0.2 */
    public double computeConfidence(Map<String, String> slots, List<TriagePayload.Department> depts) {
        long filled = REQUIRED_SLOTS.stream().filter(k -> slots.get(k) != null && !slots.get(k).isEmpty()).count();
        double reqScore = (double) filled / REQUIRED_SLOTS.size();
        long optionalFilled = SLOT_KEYS.stream().filter(k -> slots.get(k) != null && !slots.get(k).isEmpty()).count();
        double optScore = (double) optionalFilled / SLOT_KEYS.size();
        double slotScore = reqScore * 0.5 + optScore * 0.15;
        double top = depts.isEmpty() ? 0 : depts.get(0).getConfidence();
        double deptScore = top * 0.3;
        double descScore = slots.get("性质") != null && !slots.get("性质").isEmpty() ? 0.05 : 0;
        double raw = slotScore + deptScore + descScore;
        return Math.max(0, Math.min(1, Math.round(raw * 100.0) / 100.0));
    }

    /**
     * 主处理 —— 对照 makeTriage.handle。
     *
     * @param text       用户当前输入
     * @param knownSlots 上一轮已采集槽位
     * @param round      当前追问轮次（从 0 开始）
     * @param analyzeFn  可选 LLM 分析 (text, round) -> {slots, departments}；null = 纯规则
     */
    public AgentOutput<TriagePayload> run(String text, Map<String, String> knownSlots, int round,
                                          BiFunction<String, Integer, LlmAnalysis> analyzeFn) {
        if (knownSlots == null) knownSlots = new LinkedHashMap<>();
        List<AgentEvent> events = new ArrayList<>();

        // 二次红线确认
        RedFlagRule.RedFlagResult red = redFlagRule.check(text);
        if (red.hit() != null) {
            events.add(AgentEvent.builder().type("emergency").redFlag(
                    Map.of("type", red.hit().getType(), "guidance", red.hit().getGuidance())).build());
            return AgentOutput.<TriagePayload>builder()
                    .status(AgentOutput.BLOCKED)
                    .payload(TriagePayload.builder().departments(Collections.emptyList())
                            .redFlag(red.hit()).collectedSymptoms(knownSlots).nextQuestion(null).build())
                    .confidence(1).evidence(Collections.emptyList()).events(events).build();
        }

        // 槽位合并：规则抽取 + 可选 LLM
        Map<String, String> slots = mergeSlots(knownSlots, extractSlots(text));
        List<TriagePayload.Department> departments = new ArrayList<>();
        boolean usedLlm = false;
        // 模型写好的追问句（可能是空串）。只在"确实要追问"时才用得上，
        // 校验不过就退回模板 —— 见 pickQuestion / acceptableAsk。
        String llmAsk = "";
        if (analyzeFn != null) {
            try {
                LlmAnalysis out = analyzeFn.apply(text, round);
                if (out != null) {
                    slots = mergeSlots(slots, out.slots());
                    // 拷一份可变列表：下面低置信时要追加兜底科室、最后还要去重，
                    // 直接持有注入方给的列表会踩不可变集合的坑（List.of 会抛）
                    departments = out.departments() == null
                            ? new ArrayList<>() : new ArrayList<>(out.departments());
                    llmAsk = out.ask() == null ? "" : out.ask();
                    usedLlm = true;
                }
            } catch (Exception e) {
                log.warn("[分诊] LLM 分析失败，退回规则: {}", e.getMessage());
                usedLlm = false;
            }
        }
        if (departments.isEmpty()) departments = guessDepartments(slots, text);

        List<String> missing = missingSlots(slots, text);
        boolean uncertain = isUncertain(text);
        /*
         * 已经问过一轮的槽位，只要用户答过（哪怕答的是"最近"这种被判模糊的词），
         * 就不再问同一句。
         *
         * 这是防死循环的第二道锁：第一道是上面的正则（能抽出"好几个小时"），
         * 但用户可能答"好久了""说不好"这类确实抽不出时长的说法 —— 那时若还
         * 照原样追问，就变成"问了→答了→还问"。宁可少一个槽位，也不能让用户
         * 觉得系统没在听。
         *
         * 但"答不上来"要区别对待：说"不知道欸"不等于"已经回答过"，
         * 那时把问题简化成二选一再问一次（见 simpleQuestion），
         * 而不是拿"最近"这个模糊值当已答、直接跳到结论 ——
         * 用户会觉得"我说不知道，你怎么就开始下结论了"。
         */
        if (round >= 1 && !uncertain) {
            List<String> filtered = new ArrayList<>();
            for (String k : missing) {
                String v = slots.get(k);
                if (v == null || v.isEmpty()) filtered.add(k);
            }
            missing = filtered;
        }
        double confidence = computeConfidence(slots, departments);

        // 低置信：给 Top3 + 兜底，去重
        if (confidence < MIN_CONFIDENCE && departments.size() == 1) {
            List<TriagePayload.Department> extra = new ArrayList<>();
            for (String name : FALLBACK_DEPARTMENTS) {
                if (departments.stream().noneMatch(d -> d.getName().equals(name))) {
                    extra.add(TriagePayload.Department.builder().name(name).confidence(0.4)
                            .reason("作为备选，建议先到导诊台确认").build());
                }
            }
            departments.addAll(extra);
            departments = new ArrayList<>(departments.subList(0, Math.min(3, departments.size())));
        }

        // 最终去重
        Set<String> seen = new LinkedHashSet<>();
        departments.removeIf(d -> !seen.add(d.getName()));

        // 缺槽位且未达上限 → 追问（答不上来时换简化问法，不用模型那句、也不重复原句）
        if (!missing.isEmpty() && round < MAX_CLARIFY_ROUNDS) {
            String question = uncertain ? simpleQuestion(missing) : pickQuestion(llmAsk, missing, slots);
            events.add(AgentEvent.builder().type("clarify").question(question).missing(missing)
                    .options(buildClarifyOptions(missing)).build());
            Map<String, Object> degraded = usedLlm ? null
                    : degrade("槽位与科室由本地规则表推算", "rule-table");
            return AgentOutput.<TriagePayload>builder()
                    .status(AgentOutput.NEED_CLARIFY)
                    .payload(TriagePayload.builder().departments(departments).redFlag(null)
                            .collectedSymptoms(slots).nextQuestion(question).build())
                    .confidence(confidence).evidence(Collections.emptyList())
                    .events(events).degraded(degraded).build();
        }

        // 追问到上限仍未集齐
        if (!missing.isEmpty() && round >= MAX_CLARIFY_ROUNDS) {
            events.add(AgentEvent.caveat(uncertain
                    // 用户明确说估不出来，先认下来再给方向，比"已询问 N 轮"有人味
                    ? "具体时间说不太清也没关系，先按你现在说的这些给个方向；"
                      + "如果之后想起来更清楚的情况，再到门诊跟医生说一下。"
                    : "已询问 " + MAX_CLARIFY_ROUNDS
                      + " 轮，症状信息仍不完整。以下建议仅供参考，建议直接到门诊导诊台说明情况。"));
        }

        events.add(AgentEvent.builder().type("department_card").departments(
                departments.stream().map(d -> Map.<String, Object>of(
                        "name", d.getName(), "confidence", d.getConfidence(), "reason", d.getReason()))
                        .toList()).build());

        List<Map<String, Object>> evidence = new ArrayList<>();
        for (TriagePayload.Department d : departments) {
            evidence.add(Map.of("type", "rule", "id", "dept:" + d.getName(),
                    "span", List.of(0, d.getReason().length())));
        }
        Map<String, Object> degraded = usedLlm ? null
                : degrade("科室排序由关键词规则表给出", "rule-table");
        return AgentOutput.<TriagePayload>builder()
                .status(AgentOutput.OK)
                .payload(TriagePayload.builder().departments(departments).redFlag(null)
                        .collectedSymptoms(slots).nextQuestion(null).build())
                .confidence(confidence).evidence(evidence).events(events).degraded(degraded).build();
    }

    public AgentOutput<TriagePayload> run(String text) {
        return run(text, new LinkedHashMap<>(), 0, null);
    }

    /** 对照 TS 版 triage.ts 的 degrade(reason, fallback)，stage 固定为 triage */
    private static Map<String, Object> degrade(String reason, String fallback) {
        return AgentOutput.degrade("triage", reason, fallback);
    }

    /** LLM 分析结果（可选注入） */
    public record LlmAnalysis(Map<String, String> slots, List<TriagePayload.Department> departments,
                              String ask) {}

    /**
     * 追问句的可用性校验 —— 模型写的话比模板自然，但必须过闸才能出境。
     *
     * <p>为什么校验放在这里而不是信任 prompt：追问句会直接显示给患者，
     * 一句话里混进"确诊""吃什么药""别担心，应该是小问题"就是医疗风险，
     * 而 prompt 只是建议、不是保证。校验不过就退回模板，模板永远是安全的。
     */
    private static final int ASK_MIN = 4;
    private static final int ASK_MAX = 80;
    private static final List<String> ASK_BANNED = List.of(
            "确诊", "诊断为", "癌变", "肿瘤", "阿司匹林", "布洛芬", "头孢", "药量", "剂量",
            "停药", "换药", "别担心", "不用担心", "一定没事", "保证", "治愈");

    public boolean acceptableAsk(String ask) {
        if (ask == null) return false;
        String t = ask.trim();
        if (t.length() < ASK_MIN || t.length() > ASK_MAX) return false;
        if (t.indexOf('？') < 0 && t.indexOf('?') < 0) return false;
        if (t.split("\n").length > 2) return false;
        for (String bad : ASK_BANNED) {
            if (t.contains(bad)) return false;
        }
        return true;
    }

    /** 优先用模型写的追问句，不合格就用模板 */
    public String pickQuestion(String llmAsk, List<String> missing, Map<String, String> slots) {
        return acceptableAsk(llmAsk) ? llmAsk.trim() : buildQuestion(missing, slots);
    }
}
