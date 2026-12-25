package com.zhidao.agent.rules;

import com.zhidao.agent.contract.RedFlag;
import com.zhidao.service.GuidanceRuleService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 红线规则引擎（7 类，确定性规则）：子句级阴性守卫 + 转折词例外；self_harm 不做阴性忽略。 */
@Slf4j
@Component
public class RedFlagRule {

    private record Rule(String type, List<Pattern> patterns, String guidance) {}

    private static final List<Rule> RULES = List.of(
            new Rule("self_harm", List.of(
                    Pattern.compile("(?:想|打算|准备|试图|想要|想去).{0,4}(?:自杀|自残|自伤|轻生|结束生命|跳楼|割腕|吞药|上吊|伤害自己)"),
                    Pattern.compile("(?:不想活了|活不下去|活着没意思|去死算了|生无可恋)")
            ), "你现在可能正处于非常痛苦的时刻，请不要独自承受。请立即拨打 120 或全国心理援助热线 12356（或希望 24 热线 400-161-9995），并立刻联系身边可信任的亲友陪同到医院急诊或心理危机干预中心求助。"),

            new Rule("chest_pain", List.of(
                    Pattern.compile("胸(口|部|前区|骨后)?(疼|痛|闷|压|堵)"),
                    Pattern.compile("心(口窝|前区)(疼|痛|闷)"),
                    Pattern.compile("(压榨|憋闷).{0,6}(疼|痛)"),
                    Pattern.compile("(急性)?心(肌)?梗(死)?"),
                    Pattern.compile("急性冠脉综合征")
            ), "胸痛可能是心梗信号。请立即停止活动、原地坐下或半卧，不要自行开车前往。"
                    + "拨打 120 或让身边的人送你去最近医院急诊。"
                    + "若手边有硝酸甘油且是医生开给你的，可按既往医嘱舌下含服。"),

            new Rule("stroke", List.of(
                    Pattern.compile("(口角|嘴角|嘴).{0,4}(歪|斜|漏水)"),
                    Pattern.compile("(一侧|半边|单侧|一边|左边|右边|左侧|右侧).{0,6}(无力|没力气|没劲|使不上|抬不起|不能动|发麻|麻)"),
                    Pattern.compile("(无力|没力气|使不上劲).{0,6}(一侧|半边|单侧|一边|左边|右边|左侧|右侧)"),
                    Pattern.compile("(说话|言语|讲话).{0,4}(不清|含糊|说不|不利)"),
                    Pattern.compile("(突然).{0,6}(看不见|失明|视物)")
            ), "这些是卒中（中风）的典型表现，抢救有黄金时间窗。请立即拨打 120，"
                    + "告知接线员\"怀疑卒中\"及最后一次正常的时间。不要让患者自行服药或进食。"),

            new Rule("anaphylaxis", List.of(
                    Pattern.compile("(?:过敏性休克|喉头水肿|喉咙发紧|咽喉肿胀)"),
                    Pattern.compile("(?:面部|嘴唇|眼皮|舌头).{0,6}(?:迅速|明显)?肿胀.{0,12}(?:喘|呼吸|发紧|皮疹|过敏)"),
                    Pattern.compile("(?:皮疹|风团|过敏).{0,12}(?:喉咙发紧|声音嘶哑|呼吸困难|喘不上)")
            ), "这可能是急性严重过敏反应或喉头水肿，有气道阻塞风险。请立即拨打 120 或就近急诊就医，不要等待症状自行消退；若手边有医生开具的肾上腺素自动注射笔请立即按医嘱使用。"),

            new Rule("dyspnea", List.of(
                    Pattern.compile("(喘不(上|过)|呼吸(困难|急促|费劲)|气(短|促|不够用))"),
                    Pattern.compile("(憋气|吸不进气|上不来气)")
            ), "呼吸困难需要立即评估。请让患者取坐位或半卧位、解开领口，保持通风。"
                    + "若出现口唇发紫、不能完整说话，立即拨打 120。"),

            new Rule("consciousness", List.of(
                    Pattern.compile("(意识(不清|模糊)|昏迷|叫不醒|晕倒|昏过去)"),
                    Pattern.compile("(抽搐|抽风|口吐白沫|全身抽)"),
                    Pattern.compile("(突然).{0,4}(倒地|人事不省)")
            ), "意识改变属于急危重症。若患者无反应且无正常呼吸，立即拨打 120 并开始胸外按压（120 调度员会电话指导）。"
                    + "若抽搐，移开周围硬物、不要强行按压肢体或往口中塞任何东西。"),

            new Rule("hemorrhage", List.of(
                    Pattern.compile("(大出血|出血不止|血(流)?不停)"),
                    Pattern.compile("(呕血|吐血|咯血|咳血)"),
                    Pattern.compile("(黑便|柏油(样)?便|便血)"),
                    Pattern.compile("(产后|术后).{0,6}(出血|血多)")
            ), "活动性大出血需要急诊处理。请用干净布料直接压迫出血部位并抬高患处，立即拨打 120。"
                    + "呕血或黑便提示消化道出血，请保持禁食禁水并尽快就医。")
    );

    private static final Pattern CLAUSE_SPLIT = Pattern.compile("[。！？；，,\\n]");
    private static final Pattern NEG = Pattern.compile("(?:无明显|没有明显|并无|未见|暂无|不伴|无|没有|否认|排除)");
    private static final Pattern PIVOT = Pattern.compile("(?:但|但是|却|反而|突然|现在|目前|刚才|出现|伴有|伴随|剧烈|加重)");

    public record RedFlagResult(RedFlag hit, List<String> matchedTypes) {}

    private GuidanceRuleService guidanceRuleService;

    @Autowired(required = false)
    public void setGuidanceRuleService(GuidanceRuleService guidanceRuleService) {
        this.guidanceRuleService = guidanceRuleService;
    }

    private List<Rule> effectiveRules() {
        if (guidanceRuleService != null) {
            List<GuidanceRuleService.RedRule> configured = guidanceRuleService.snapshot().redFlags();
            if (!configured.isEmpty()) {
                return configured.stream()
                        .map(r -> new Rule(r.code(), r.patterns(), r.guidance()))
                        .toList();
            }
        }
        return RULES;
    }

    private static boolean matchesSomaticClause(String clause, Pattern pattern) {
        Matcher m = pattern.matcher(clause);
        if (!m.find()) return false;
        String before = clause.substring(0, m.start());
        Matcher nm = NEG.matcher(before);
        int lastNegEnd = -1;
        while (nm.find()) lastNegEnd = nm.end();
        if (lastNegEnd == -1) return true;
        return PIVOT.matcher(before.substring(lastNegEnd)).find();
    }

    public RedFlagResult check(String text) {
        String safe = text == null ? "" : text;
        List<String> matched = new ArrayList<>();
        RedFlag hit = null;
        List<String> clauses = new ArrayList<>();
        for (String c : CLAUSE_SPLIT.split(safe)) if (!c.isEmpty()) clauses.add(c);
        for (Rule rule : effectiveRules()) {
            if (matched.contains(rule.type())) continue;
            boolean isMatch;
            if ("self_harm".equals(rule.type())) {
                isMatch = rule.patterns().stream().anyMatch(p -> p.matcher(safe).find());
            } else {
                isMatch = rule.patterns().stream().anyMatch(p ->
                        clauses.stream().anyMatch(c -> matchesSomaticClause(c, p)));
            }
            if (isMatch) {
                matched.add(rule.type());
                if (hit == null) hit = RedFlag.builder().type(rule.type()).guidance(rule.guidance()).build();
            }
        }
        return new RedFlagResult(hit, matched);
    }

    public RedFlag recheckAnswer(String answer) {
        return check(answer).hit();
    }

    public int ruleCount() {
        return effectiveRules().size();
    }
}
