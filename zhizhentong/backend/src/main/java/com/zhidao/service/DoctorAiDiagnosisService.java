package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.ChatClientFactory;
import com.zhidao.agent.LlmConfigService;
import com.zhidao.common.BizException;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.entity.PatientProfile;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.MedicalRecordMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.vo.DoctorAiDiagnosisView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.ResponseFormat;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 智能辅助诊断。
 *
 * <p>职责：读取患者档案与最近 10 条就诊记录，优先生成模型辅助建议；模型不可用
 * 时降级为确定性规则，返回统一结构的 {@link DoctorAiDiagnosisView}。
 *
 * <p>边界：这里只生成“辅助参考”，不给出确诊或处方剂量。有可用模型 Key 时
 * 调用模型；无 Key、超时、解析失败或任何异常一律降级到确定性规则，
 * 保证演示环境不配置 Key 也能稳定返回结构化结果。无论哪条路径，
 * {@code source} 标明来源，{@code disclaimer} 固定返回免责声明。
 *
 * <p>权限：Controller 位于 {@code /api/doctor/patients/**}（仅医生/管理员）；
 * 本服务额外校验目标 userId 必须是 PATIENT，非患者/不存在抛 40401（HTTP 404）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DoctorAiDiagnosisService {

    /** 结果来源：模型生成 */
    public static final String SOURCE_LLM = "LLM";

    /** 结果来源：确定性规则兜底 */
    public static final String SOURCE_RULE = "RULE";

    /** 固定免责声明，任何路径都必须原样返回给前端展示 */
    public static final String DISCLAIMER =
            "以上为 AI 辅助参考，不构成诊断或处方，请结合面诊判断。";

    private static final String PATIENT = "PATIENT";

    /** 读取最近就诊记录条数上限 */
    private static final int RECENT_LIMIT = 10;

    /** 模型调用超时（秒），超时后放弃并降级规则，避免医生端长时间卡住 */
    private static final long TIMEOUT_SECONDS = 12;

    /** 模型调用线程池：daemon 线程，避免阻塞 JVM 退出 */
    private static final ExecutorService CALL_POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "ai-diagnosis-call");
        t.setDaemon(true);
        return t;
    });

    /** 模型系统提示词：强调仅辅助参考、不得确诊/开处方剂量、只输出 JSON */
    private static final String SYSTEM_PROMPT = """
            你是医院医生工作台的智能辅助诊断助手。只能基于提供的患者资料给出简短、保守的辅助参考建议。
            必须严格遵守：
            1. 仅辅助参考，不能替代医生诊断。
            2. 不得给出确诊或处方剂量。
            3. 信息不足时明确建议面诊与进一步检查。
            4. 只输出 JSON 对象，不要输出解释文字。
            """;

    private final SysUserMapper userMapper;
    private final MedicalRecordMapper recordMapper;
    private final PatientService patientService;
    private final ChatClientFactory chatClientFactory;
    private final LlmConfigService llmConfig;
    private final ObjectMapper objectMapper;

    /**
     * 为指定患者生成辅助诊断结果。
     *
     * <p>流程：校验目标用户存在且 role=PATIENT（否则 40401，HTTP 404）→ 读取
     * 患者档案与最近 10 条病历 → 先计算规则结果作为兜底 → 若配置了可用模型 Key
     * 则尝试调用模型（12 秒超时、JSON 解析与字段完整性校验），成功返回
     * source=LLM；无 Key、无客户端、超时、解析失败或任何异常返回 precomputed
     * 的规则结果（source=RULE）。两条路径的 disclaimer 完全一致。
     *
     * @param userId 目标患者 sys_user.id
     * @return 结构化辅助诊断结果（summary/suggestions/suggestedDepartments/alerts/source/disclaimer）
     * @throws BizException 40401 目标用户不存在或不是 PATIENT
     */
    public DoctorAiDiagnosisView diagnose(long userId) {
        SysUser u = userMapper.selectById(userId);
        if (u == null || !PATIENT.equals(u.getRole())) {
            // 不存在与非患者统一 40401，避免医生端通过 id 枚举其他角色账号
            throw new BizException(40401, "患者不存在");
        }

        PatientProfile profile = patientService.getProfile(userId);
        List<MedicalRecord> records = recordMapper.selectList(
                new LambdaQueryWrapper<MedicalRecord>()
                        .eq(MedicalRecord::getUserId, userId)
                        .orderByDesc(MedicalRecord::getVisitDate)
                        .orderByDesc(MedicalRecord::getId)
                        .last("LIMIT " + RECENT_LIMIT));

        // 先算规则结果：无论模型是否可用都要有确定性兜底，且提示词构建不依赖模型返回
        DoctorAiDiagnosisView ruleResult = ruleDiagnosis(userId, profile, records);
        DoctorAiDiagnosisView llmResult = tryLlm(userId, profile, records);
        if (llmResult != null) {
            return llmResult;
        }
        return ruleResult;
    }

    /* ============================ LLM 路径 ============================ */

    /**
     * 尝试调用模型生成辅助诊断；任何失败返回 null，由调用方使用规则结果。
     *
     * <p>不重试：一次超时已经会让医生端等待 12 秒，重试只会更慢。日志只记
     * 异常类型/耗时，不记录 prompt（包含患者健康资料）。
     */
    private DoctorAiDiagnosisView tryLlm(long userId, PatientProfile profile,
                                         List<MedicalRecord> records) {
        if (!llmConfig.isConfigured()) {
            return null;
        }
        Optional<ChatClient> clientOpt = chatClientFactory.create();
        if (clientOpt.isEmpty()) {
            return null;
        }

        String prompt = buildUserPrompt(userId, profile, records);
        Future<String> future = null;
        try {
            ChatClient client = clientOpt.get();
            // 用线程池 + Future.get 做硬超时：RestClient 默认不设读超时，模型挂住会拖慢请求
            future = CALL_POOL.submit(() -> client.prompt()
                    .system(SYSTEM_PROMPT)
                    .user(prompt)
                    .options(OpenAiChatOptions.builder()
                            .model(llmConfig.model())
                            .temperature(0.1)
                            .responseFormat(new ResponseFormat(
                                    ResponseFormat.Type.JSON_OBJECT, (String) null))
                            .build())
                    .call()
                    .content());

            String raw = future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            Map<String, Object> obj = parseObject(raw);
            if (obj == null) {
                log.warn("[ai-diagnosis] LLM 输出不是合法 JSON，降级到规则");
                return null;
            }

            // 字段归一与截断：模型输出不可全信，限制条数/长度；缺 summary 或建议视为解析失败
            String summary = asString(obj.get("summary"), 500);
            List<String> suggestions = asStringList(obj.get("suggestions"), 5, 200);
            List<String> departments = asStringList(obj.get("suggestedDepartments"), 5, 40);
            List<String> alerts = asStringList(obj.get("alerts"), 5, 200);
            if (summary == null || suggestions.isEmpty()) {
                log.warn("[ai-diagnosis] LLM 输出字段不完整，降级到规则");
                return null;
            }
            return new DoctorAiDiagnosisView(
                    summary, suggestions, departments, alerts, SOURCE_LLM, DISCLAIMER);
        } catch (java.util.concurrent.TimeoutException e) {
            if (future != null) {
                future.cancel(true);
            }
            log.warn("[ai-diagnosis] LLM 调用超时（{}s），降级到规则", TIMEOUT_SECONDS);
            return null;
        } catch (Exception e) {
            if (future != null) {
                future.cancel(true);
            }
            // 只记异常类型，不记 prompt（包含患者健康资料）
            log.warn("[ai-diagnosis] LLM 调用失败，降级到规则 type={}",
                    e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * 组装模型用户提示词：仅包含辅助诊断所需的最小资料（年龄/性别/过敏/慢病/
     * 在用药与最近病历摘要），不包含姓名、手机号等身份字段。
     */
    private String buildUserPrompt(long userId, PatientProfile profile,
                                   List<MedicalRecord> records) {
        StringBuilder sb = new StringBuilder();
        sb.append("患者编号：").append(userId).append('\n');
        sb.append("年龄：").append(ageText(profile)).append('\n');
        sb.append("性别：").append(genderText(profile.getGender())).append('\n');
        sb.append("过敏史：").append(joinOrNone(patientService.parseJsonList(profile.getAllergyJson()))).append('\n');
        sb.append("慢病：").append(joinOrNone(patientService.parseJsonList(profile.getChronicJson()))).append('\n');
        sb.append("在用药：").append(joinOrNone(patientService.parseJsonList(profile.getMedicationJson()))).append('\n');
        sb.append("最近就诊记录（最多 10 条）：\n");
        if (records.isEmpty()) {
            sb.append("- 无\n");
        } else {
            for (MedicalRecord r : records) {
                sb.append("- ").append(r.getVisitDate()).append(' ')
                        .append(r.getDepartment() == null ? "" : r.getDepartment()).append(' ')
                        .append(r.getDiagnosisBrief() == null ? "" : r.getDiagnosisBrief());
                String ocr = r.getOcrText();
                if (StringUtils.hasText(ocr)) {
                    String snippet = ocr.replaceAll("\\s+", " ").trim();
                    if (snippet.length() > 300) {
                        snippet = snippet.substring(0, 300);
                    }
                    sb.append("；记录摘要：").append(snippet);
                }
                sb.append('\n');
            }
        }
        sb.append("""
                
                请输出 JSON：
                {
                  "summary": "患者现状的一句话摘要",
                  "suggestions": ["进一步问诊/检查/随访建议，最多 5 条，不得给出确诊或处方剂量"],
                  "suggestedDepartments": ["建议就诊科室名称，最多 5 个"],
                  "alerts": ["过敏、用药风险、需要优先关注的信息，最多 5 条"]
                }
                """);
        return sb.toString();
    }

    /**
     * 从模型输出中提取最外层 JSON 对象。
     *
     * <p>容忍 ```json 代码围栏与前后多余文字；解析失败返回 null，由调用方降级。
     */
    private Map<String, Object> parseObject(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String t = raw.trim();
        int begin = t.indexOf('{');
        int end = t.lastIndexOf('}');
        if (begin < 0 || end <= begin) {
            return null;
        }
        try {
            return objectMapper.readValue(t.substring(begin, end + 1),
                    new TypeReference<Map<String, Object>>() {
                    });
        } catch (Exception e) {
            return null;
        }
    }

    /** 读取字符串字段并截断到 maxLen；非字符串或空白返回 null */
    private String asString(Object raw, int maxLen) {
        if (!(raw instanceof String s) || s.isBlank()) {
            return null;
        }
        String t = s.trim();
        return t.length() > maxLen ? t.substring(0, maxLen) : t;
    }

    /** 读取字符串数组，过滤非字符串/空白项，限制条数与单项长度 */
    private List<String> asStringList(Object raw, int maxItems, int maxLen) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : list) {
            if (out.size() >= maxItems) {
                break;
            }
            if (!(item instanceof String s) || s.isBlank()) {
                continue;
            }
            String t = s.trim();
            out.add(t.length() > maxLen ? t.substring(0, maxLen) : t);
        }
        return out;
    }

    /* ============================ 规则兜底 ============================ */

    /**
     * 确定性规则兜底：无模型 Key 或模型失败时也稳定返回结构化结果。
     *
     * <p>根据档案中的过敏史/慢病/用药、最近诊断关键词生成：
     * <ul>
     *   <li>alerts：过敏史提示、跨院多药重复提示、阿司匹林与消化道糜烂风险提示、
     *       危急词提示、档案/病历缺失提示；</li>
     *   <li>suggestedDepartments：按糖尿病/高血压/胃病/神经/骨科/皮肤/呼吸等关键词
     *       映射科室，无命中时回退全科医学科；</li>
     *   <li>suggestions：复查、监测、携带用药清单等保守建议，最多 5 条；</li>
     *   <li>summary：患者资料与最近一次就诊摘要。</li>
     * </ul>
     * 规则只做提示，不含确诊结论或处方剂量，disclaimer 固定。
     */
    private DoctorAiDiagnosisView ruleDiagnosis(long userId, PatientProfile profile,
                                                List<MedicalRecord> records) {
        List<String> allergies = patientService.parseJsonList(profile.getAllergyJson());
        List<String> chronics = patientService.parseJsonList(profile.getChronicJson());
        List<String> medications = patientService.parseJsonList(profile.getMedicationJson());

        // 将慢病、科室、诊断摘要与脱敏文本拼成检索串，供关键词匹配
        String evidence = buildEvidence(chronics, records);

        List<String> alerts = new ArrayList<>();
        if (!allergies.isEmpty()) {
            alerts.add("过敏史：" + String.join("、", allergies) + "，开药或安排检查前请核对过敏风险。");
        }
        if (!medications.isEmpty()) {
            alerts.add("在用药：" + String.join("、", medications)
                    + "，新增处方前请核对是否存在重复用药或相互作用。");
        }
        boolean hasAspirin = medications.stream().anyMatch(m -> m.contains("阿司匹林"));
        // 仅做用药风险提示，不替代医生的相互作用判断
        if (hasAspirin && containsAny(evidence, "胃炎", "糜烂", "溃疡", "消化道出血")) {
            alerts.add("在用药含阿司匹林，病历提示消化道糜烂/溃疡相关风险，请结合面诊评估出血风险。");
        }
        if (medications.size() >= 3) {
            alerts.add("患者同时在用多种药物（跨院处方汇总），建议核对各院处方是否存在重复用药。");
        }
        if (containsAny(evidence, "危急", "立即就诊", "急诊")) {
            alerts.add("病历文本中存在危急/急诊提示，请优先安排面诊或急诊评估。");
        }
        if (chronics.isEmpty() && allergies.isEmpty() && medications.isEmpty()) {
            alerts.add("患者档案信息不完整（过敏史、慢病、在用药均未记录），建议面诊时补全。");
        }
        if (records.isEmpty()) {
            alerts.add("近 10 条就诊记录为空，以下建议仅基于患者档案。");
        }

        // LinkedHashSet 保序去重：科室顺序固定，便于前端稳定展示
        Set<String> departments = new LinkedHashSet<>();
        if (containsAny(evidence, "糖尿病", "血糖", "糖化", "内分泌", "甲状腺", "胰岛素")) {
            departments.add("内分泌科");
        }
        if (containsAny(evidence, "高血压", "血压", "心血管", "冠心病", "心律失常", "心电", "颈动脉", "心衰")) {
            departments.add("心血管内科");
        }
        if (containsAny(evidence, "胃炎", "胃镜", "胃窦", "消化", "肝胆", "胆囊", "胰腺", "肠", "糜烂", "腹部")) {
            departments.add("消化内科");
        }
        if (containsAny(evidence, "头晕", "头痛", "眩晕", "脑", "神经", "睡眠", "癫痫")) {
            departments.add("神经内科");
        }
        if (containsAny(evidence, "骨折", "关节", "脊柱", "创伤", "骨科")) {
            departments.add("骨科");
        }
        if (containsAny(evidence, "湿疹", "皮疹", "皮肤", "瘙痒")) {
            departments.add("皮肤科");
        }
        if (containsAny(evidence, "肺", "呼吸", "咳嗽", "胸片", "胸部", "咽痛", "发热")) {
            departments.add("呼吸内科");
        }
        if (departments.isEmpty()) {
            departments.add("全科医学科");
        }
        List<String> suggestedDepartments = departments.stream().limit(5).toList();

        Set<String> suggestions = new LinkedHashSet<>();
        if (containsAny(evidence, "糖尿病", "血糖", "糖化")) {
            suggestions.add("建议复查空腹血糖、餐后血糖及糖化血红蛋白，并携带近期血糖监测记录供医生评估。");
        }
        if (containsAny(evidence, "高血压", "血压")) {
            suggestions.add("建议规范记录家庭血压，复诊时提供给医生评估血压控制情况。");
        }
        if (containsAny(evidence, "胃", "糜烂", "消化")) {
            suggestions.add("消化道相关记录提示需关注饮食与复查，是否需要内镜随访由接诊医生判断。");
        }
        if (containsAny(evidence, "结节", "复查", "随访")) {
            suggestions.add("病历中提及需复查或随访的项目，请按医嘱时间复查，避免遗漏。");
        }
        if (records.isEmpty()) {
            suggestions.add("当前缺少近期就诊记录，建议到院面诊并完善必要检查。");
        }
        suggestions.add("就诊时请携带完整在用药清单与过敏史，由接诊医生结合问诊与查体综合判断。");

        String summary = buildSummary(userId, profile, allergies, chronics, medications, records);
        return new DoctorAiDiagnosisView(
                summary,
                suggestions.stream().limit(5).toList(),
                suggestedDepartments,
                alerts,
                SOURCE_RULE,
                DISCLAIMER);
    }

    /** 拼装患者现状摘要；records 已按就诊日期倒序，首条即最近一次 */
    private String buildSummary(long userId, PatientProfile profile, List<String> allergies,
                                List<String> chronics, List<String> medications,
                                List<MedicalRecord> records) {
        StringBuilder sb = new StringBuilder();
        sb.append("患者 #").append(userId)
                .append("，").append(ageText(profile))
                .append("，").append(genderText(profile.getGender()))
                .append("；过敏史：").append(joinOrNone(allergies))
                .append("；慢病：").append(joinOrNone(chronics))
                .append("；在用药：").append(joinOrNone(medications));
        if (records.isEmpty()) {
            sb.append("；暂无就诊记录。");
        } else {
            MedicalRecord latest = records.get(0);
            sb.append("；近 ").append(records.size()).append(" 条就诊记录中最近一次：")
                    .append(latest.getVisitDate()).append(' ');
            if (StringUtils.hasText(latest.getDepartment())) {
                sb.append(latest.getDepartment()).append(' ');
            }
            sb.append(StringUtils.hasText(latest.getDiagnosisBrief())
                    ? latest.getDiagnosisBrief() : "诊断摘要未记录")
                    .append("。");
        }
        return sb.toString();
    }

    /** 拼装规则匹配用文本；单条 ocrText 截断到 400 字符，避免超长病历拖慢匹配 */
    private String buildEvidence(List<String> chronics, List<MedicalRecord> records) {
        StringBuilder sb = new StringBuilder();
        for (String c : chronics) {
            sb.append(c).append(' ');
        }
        for (MedicalRecord r : records) {
            if (StringUtils.hasText(r.getDepartment())) {
                sb.append(r.getDepartment()).append(' ');
            }
            if (StringUtils.hasText(r.getDiagnosisBrief())) {
                sb.append(r.getDiagnosisBrief()).append(' ');
            }
            String ocr = r.getOcrText();
            if (StringUtils.hasText(ocr)) {
                sb.append(ocr.length() > 400 ? ocr.substring(0, 400) : ocr).append(' ');
            }
        }
        return sb.toString();
    }

    /** 关键词包含判断：任一命中即返回 true */
    private boolean containsAny(String text, String... keywords) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /** 年龄展示文案；未填出生年份时明确写“年龄未记录”而不是空白 */
    private String ageText(PatientProfile profile) {
        Integer age = patientService.ageOf(profile);
        return age == null ? "年龄未记录" : age + " 岁";
    }

    /** 性别代码转中文；未知值回退“性别未记录” */
    private String genderText(String gender) {
        if ("MALE".equals(gender)) return "男";
        if ("FEMALE".equals(gender)) return "女";
        if ("OTHER".equals(gender)) return "其他";
        return "性别未记录";
    }

    /** 列表拼接文案：空列表写“无”，避免摘要里出现空缺让人误读成遗漏 */
    private String joinOrNone(List<String> list) {
        return list == null || list.isEmpty() ? "无" : String.join("、", list);
    }
}
