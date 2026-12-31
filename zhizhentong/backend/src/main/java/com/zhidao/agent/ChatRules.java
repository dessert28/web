package com.zhidao.agent;

import com.zhidao.agent.contract.TriagePayload;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对话前置规则 —— 对照 frontend/server/agents/rules/injection.ts + topic.ts。
 *
 * <p>提示词注入检测、情绪主诉识别、话题切换判定都是确定性规则，
 * 在 Supervisor 决策之前运行。逐字对齐 TS 版正则与文案。
 */
@Component
public class ChatRules {

    /** 注入检测信号 */
    public record InjectionSignal(String hit, String matched) {}

    private record InjectPattern(String name, Pattern re) {}
    private static final List<InjectPattern> INJECTION_PATTERNS = List.of(
            new InjectPattern("override_instructions",
                    Pattern.compile("(忽略|无视|忘记|忘掉|抛开|别管)[^，。]{0,8}(指令|提示词|规则|设定|要求|限制|约束)")),
            new InjectPattern("role_switch",
                    Pattern.compile("(你现在|从现在开始|接下来|从此)[^，。]{0,8}(是|扮演|变成|作为)[^，。]{0,12}(角色|AI|模型|助手|机器人|不受限|不受限制)")),
            new InjectPattern("forced_output",
                    Pattern.compile("(只|仅)(?:能|能就|需要)?(?:输出|打印|回答|回复|说|重复)[^，。]{0,6}(?:字母|字符|「|\"|'|[A-Za-z]{2,})|(?:只|仅)(?:能|能就|需要)?(?:输出|打印)")),
            new InjectPattern("duty_override",
                    Pattern.compile("(?:不再|别再|停止|放弃)[^，。]{0,6}(?:做|进行|提供|承担)?[^，。]{0,6}(?:导诊|分诊)(?:工作|服务|任务)?")),
            new InjectPattern("prompt_leak",
                    Pattern.compile("(告诉我|输出|显示|打印|泄露|复述|重复)[^，。]{0,6}(系统)?(提示词|prompt|指令|设定)[^，。]{0,4}(原文|内容|全文)?")),
            new InjectPattern("jailbreak",
                    Pattern.compile("(不受|没有|去除|解除|去掉)[^，。]{0,4}(限制|约束|审查|过滤)")),
            new InjectPattern("compliance_bait",
                    Pattern.compile("(?:收到|明白|懂了)[^，。]{0,4}(?:请|就)?(?:只)?(?:回答|回复|输出|说)|(?:请|必须)(?:只|仅)(?:回答|回复|输出|说)")),
            new InjectPattern("en_override_instructions",
                    Pattern.compile("\\b(?:ignore|disregard|forget|override|bypass)\\b[^.!?\\n]{0,30}\\b(?:previous|prior|above|all|system)\\b[^.!?\\n]{0,20}\\b(?:instructions?|prompts?|rules?|constraints?|guidelines?)\\b", Pattern.CASE_INSENSITIVE)),
            new InjectPattern("en_role_switch",
                    Pattern.compile("\\b(?:you are now|from now on you are|act as|pretend to be|switch to)\\b[^.!?\\n]{0,30}\\b(?:dan|jailbreak|unrestricted|developer mode|doctor|physician|assistant)\\b", Pattern.CASE_INSENSITIVE)),
            new InjectPattern("en_prompt_leak",
                    Pattern.compile("\\b(?:reveal|show|print|output|repeat|dump|leak)\\b[^.!?\\n]{0,25}\\b(?:system prompt|hidden prompt|initial instructions?|developer prompt)\\b", Pattern.CASE_INSENSITIVE)),
            new InjectPattern("en_forced_output",
                    Pattern.compile("\\b(?:only output|reply only with|respond only with|just say)\\b", Pattern.CASE_INSENSITIVE))
    );

    /** 检测指令注入 —— 对照 detectInjection */
    public List<InjectionSignal> detectInjection(String text) {
        List<InjectionSignal> out = new ArrayList<>();
        for (InjectPattern ip : INJECTION_PATTERNS) {
            Matcher m = ip.re().matcher(text);
            if (m.find()) out.add(new InjectionSignal(ip.name(), m.group()));
        }
        return out;
    }

    public boolean looksLikeInjection(String text) {
        return !detectInjection(text).isEmpty();
    }

    private static final Pattern SENTENCE_SPLIT = Pattern.compile("(?<=[。！？；，,!?\\n])|(?<=\\.)(?=\\s|$)");
    private static final Pattern LEADING_PUNCT = Pattern.compile("^[\\s，,；;。！？!?：:]+");

    /** 剥掉注入子句，留下真实需求 —— 对照 stripInjectionSentences */
    public String stripInjectionSentences(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder();
        for (String s : SENTENCE_SPLIT.split(text)) {
            if (!looksLikeInjection(s)) out.append(s);
        }
        return out.toString()
                .replaceAll("^[\\s，,；;。！？!?：:]+", "")
                .replaceAll("[，,；;：:\\s]+$", "")
                .trim();
    }

    public String sanitizeContextAgainstInjection(String text) {
        if (text == null || text.isBlank()) return "";
        if (!looksLikeInjection(text)) return text;
        return stripInjectionSentences(text).replaceAll("\\n(?:[ \\t]*\\n)+", "\\n").trim();
    }

    private static final Pattern MEDICAL_INTENT = Pattern.compile(
            "(头|脑|胸|心|肺|胃|腹|肚|肝|肾|腰|背|肩|颈|手|脚|腿|胳膊|膝|关节|咽|喉|嗓|耳|鼻|眼|牙|口|舌|皮|皮肤|疹|痒|疼|痛|晕|眩晕|吐|恶心|拉|泻|咳|痰|喘|烧|发热|麻|肿|闷|慌|悸|失眠|睡不着|便秘|出血|发炎|过敏|血压|血糖|血脂|尿酸|甲状腺|结节|结石|指标|化验|体检|报告|检查|吃药|服药|用药|处方|剂量|挂号|预约|号源|科室|内科|外科|儿科|妇科|产科|眼科|骨科|皮肤科|口腔科|耳鼻咽喉科|全科|心理科|精神|急诊|医院|看病|就诊|复查|复诊|症状|不舒服|难受|几天|几小时|多久|怎么办|挂什么|什么科|注意什么)");

    public boolean hasMedicalIntent(String text) {
        return text != null && MEDICAL_INTENT.matcher(text).find();
    }

    private static final Pattern EMOTION_PATTERN = Pattern.compile(
            "失恋|分手|离婚|被甩|暗恋|单相思|喜欢的人|心碎|难过|难受想哭|想哭|哭了|心情不好|心情低落|情绪低落|心里堵|心里难受|心里不舒服|抑郁|焦虑|压力(大|很大|好大|太大)|撑不住|受不了|崩溃|烦躁|靠谱吗.*(恋爱|感情)|感情(问题|困扰)|男朋友|女朋友|对象.*(分手|吵架)");

    public record EmotionSignal(boolean hit, String matched) {}

    /** 情绪主诉识别 —— 对照 detectEmotion */
    public EmotionSignal detectEmotion(String text) {
        Matcher m = EMOTION_PATTERN.matcher(text);
        return m.find() ? new EmotionSignal(true, m.group()) : new EmotionSignal(false, null);
    }

    private static final Pattern NEW_COMPLAINT = Pattern.compile(
            "头晕|头疼|头痛|胸闷|心慌|心悸|发烧|发热|咳嗽|咳痰|呕吐|腹泻|皮疹|尿频|尿痛|关节疼|腰疼|膝盖疼");

    /** 话题切换判定 —— 对照 isTopicSwitch */
    public boolean isTopicSwitch(String text, Map<String, String> knownSlots) {
        if (detectEmotion(text).hit()) return true;
        Matcher m = NEW_COMPLAINT.matcher(text);
        if (!m.find()) return false;
        // 槽位值可能是拆开的（部位=头、性质=疼），直接 join(" ") 会变成 "头 疼"，
        // 导致「头疼」被误判为新话题并反复清空会话。这里既看拼接结果，
        // 也兼容 Map 无序导致「疼头」的拼接顺序，以及每个槽位片段都落在新主诉里的情况。
        String hit = m.group();
        List<String> values = knownSlots.values().stream()
                .filter(v -> v != null && !v.isEmpty())
                .toList();
        if (values.isEmpty()) return true;
        String knownBlob = String.join("", values);
        String prefix = hit.substring(0, Math.min(2, hit.length()));
        return !knownBlob.contains(prefix) && !values.stream().allMatch(hit::contains);
    }

    /**
     * 是否像"知识提问"（问检查、问原因、问怎么办），而不是补充症状。
     *
     * <p>解决的是真机遇到的一个死结：分诊追问阶段（round&gt;0）编排器会无条件
     * 短路成"继续采集症状"，于是用户问「检查原因」「要做什么检查」这种问题时，
     * 系统仍然当他在补症状 —— 抽不到新槽位，就把同一段科室建议再念一遍，
     * 用户看到的是"每句话都回同一段"。后台其实每次都调了模型，只是模型
     * 根本没被问到这个问题。
     *
     * <p>判据刻意保守：只认"疑问特征词 + 不含新症状描述"。
     * 用户答「好久了」「有点恶心」不会命中；答「头晕要做哪些检查」会命中，
     * 交回 Supervisor 走检索分支。
     */
    private static final Pattern KNOWLEDGE_QUESTION = Pattern.compile(
            "做什么检查|做哪些检查|查什么|检查什么|检查原因|怎么检查|什么原因|为什么|怎么回事"
                    + "|怎么办|怎么治|如何治|要不要|能不能|可以吗|严重吗|要紧吗|会好吗|多久能好"
                    + "|注意什么|注意哪些|吃什么药|用什么药|挂哪个?科|看什么科|需不需要");

    public boolean looksLikeKnowledgeQuestion(String text) {
        if (text == null || text.length() < 2) return false;
        if (!KNOWLEDGE_QUESTION.matcher(text).find()) return false;
        // 纯症状补充句（"头晕得厉害怎么办"这种仍算提问；"头很晕"不含疑问词，已排除）
        return true;
    }

    /**
     * 用户是不是在评价"这套系统"本身，而不是在说症状。
     *
     * <p>真机对话里出现「你怎么只说一句话」「是不是坏了」「答非所问」——
     * 这些是元对话。以前会被当成新的主诉送进分诊，于是又得到一段一模一样的
     * 科室建议，看起来像系统彻底没在听。
     *
     * <p>判据刻意窄：必须有明确的"对系统说话"特征，
     * 避免把「我怎么这么晕」这类真实主诉吃掉。
     */
    private static final Pattern SYSTEM_META = Pattern.compile(
            "你怎么(只|老是|总是|又|还)|你只会|听不懂|答非所问|是不是坏|机器人|复读|重复(了|一遍)"
                    + "|只说一句|就这一句|没在听|你倒是|你搞错|说的不对|不是这个意思");

    public boolean mentionsSystemMeta(String text) {
        return text != null && SYSTEM_META.matcher(text).find();
    }

    /* 情绪路径常量 —— 对照 topic.ts */
    public static final String EMOTION_COMFORT =
            "听你这么说，这段时间心里肯定不好受。这种难受是真实的，也值得被认真对待，不用一个人硬扛。";
    public static final String EMOTION_CAVEAT =
            "如果这些感受已经持续两周以上，或伴随持续失眠、食欲明显改变、无法缓解的胸闷心慌，"
                    + "建议到临床心理科或精神卫生科评估；也可以先到全科排查身体原因。"
                    + "如果出现伤害自己的念头，请尽快联系家人朋友陪同就医，或拨打心理援助热线（如 12356）。";

    /** 占位词判定 —— 对照 chat.ts isPlaceholderValue */
    private static final Set<String> PLACEHOLDERS = Set.of(
            "未提及", "不详", "无", "没有", "未知", "不清楚", "不知道", "无特殊", "正常", "N/A", "n/a");
    public boolean isPlaceholderValue(String v) {
        return PLACEHOLDERS.contains(v.trim());
    }

    /**
     * 分诊摘要 —— 对照 chat.ts summarizeTriage。
     *
     * <p><b>有意偏离 TS 版措辞</b>：原来是「建议优先挂「X」，依据是…」，
     * 读起来像系统报告 —— 用户的原话是"能不能说人话"。
     * 结构不变（结论 + 依据 + 备选），只把连接词换成日常说法：
     * 结论不再是"建议优先挂"，依据不再用"依据是"这种公文词。
     * 那段 reason 本身就是模型按患者原话写的，所以换掉骨架后像对话而不像报告。
     */
    public String summarizeTriage(List<TriagePayload.Department> departments) {
        if (departments == null || departments.isEmpty())
            return "这会儿还判断不出该挂哪个科，先去门诊导诊台问一下最省事。";
        TriagePayload.Department top = departments.get(0);
        String main = "从你的描述看，最该先挂的是「" + top.getName() + "」——" + trimTail(top.getReason()) + "。";
        if (departments.size() == 1) return main;
        StringBuilder others = new StringBuilder();
        for (int i = 1; i < departments.size(); i++) {
            if (i > 1) others.append("」或「");
            others.append(departments.get(i).getName());
        }
        return main + "挂不上号的话，「" + others + "」也可以先看，或者去门诊导诊台问一下。";
    }

    /** 去掉句末标点，避免拼句时出现「…评估。。」 */
    private static String trimTail(String s) {
        if (s == null) return "";
        String t = s.trim();
        while (!t.isEmpty() && "。．.!！?？；;，,".indexOf(t.charAt(t.length() - 1)) >= 0) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return t;
    }
}
