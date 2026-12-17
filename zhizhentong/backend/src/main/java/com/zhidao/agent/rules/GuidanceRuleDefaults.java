package com.zhidao.agent.rules;

import java.util.List;

/**
 * 导诊规则默认基线（由管理端 guidance_rule 表接管运行时配置）。
 *
 * <p>三类规则：
 * <ul>
 *   <li>{@link RedFlagDef} 急症红线：命中即短路，不经过大模型；</li>
 *   <li>{@link DeptDef} 分诊科室规则：按关键词匹配推荐科室与理由；</li>
 *   <li>{@link SafetyDef} 安全审查规则：拦截诊断/处方/剂量/停药等越界回答。</li>
 * </ul>
 *
 * <p>首次启动时若 guidance_rule 表为空，GuidanceRuleService 会把这里的三组
 * 默认值写入数据库；之后运行时只读数据库里的启用规则，管理端改动即时生效。
 * 没有注入数据库服务（单元测试直接 new Agent）时，Agent 也回退到这组默认值，
 * 保证纯规则行为与迁移前逐字一致。
 */
public final class GuidanceRuleDefaults {

    private GuidanceRuleDefaults() {
    }

    /** 急症红线默认规则 */
    public record RedFlagDef(String code, String name, List<String> patterns, String guidance) {
    }

    /** 分诊科室默认规则 */
    public record DeptDef(String code, String name, String pattern,
                          List<String> departments, String reason) {
    }

    /** 安全审查默认规则 */
    public record SafetyDef(String code, String name, String pattern,
                            String action, String detail, String replacement) {
    }

    /** 五类急症红线：胸痛 / 卒中 / 呼吸困难 / 意识改变 / 大出血 */
    public static final List<RedFlagDef> RED_FLAGS = List.of(
            new RedFlagDef("chest_pain", "胸痛", List.of(
                    "胸(口|部|前区|骨后)?(疼|痛|闷|压|堵)",
                    "心(口窝|前区)(疼|痛|闷)",
                    "(压榨|憋闷).{0,6}(疼|痛)",
                    "(急性)?心(肌)?梗(死)?",
                    "急性冠脉综合征"
            ), "胸痛可能是心梗信号。请立即停止活动、原地坐下或半卧，不要自行开车前往。"
                    + "拨打 120 或让身边的人送你去最近医院急诊。"
                    + "若手边有硝酸甘油且是医生开给你的，可按既往医嘱舌下含服。"),

            new RedFlagDef("stroke", "卒中", List.of(
                    "(口角|嘴角|嘴).{0,4}(歪|斜|漏水)",
                    "(一侧|半边|单侧|一边|左边|右边|左侧|右侧).{0,6}(无力|没力气|没劲|使不上|抬不起|不能动|发麻|麻)",
                    "(无力|没力气|使不上劲).{0,6}(一侧|半边|单侧|一边|左边|右边|左侧|右侧)",
                    "(说话|言语|讲话).{0,4}(不清|含糊|说不|不利)",
                    "(突然).{0,6}(看不见|失明|视物)"
            ), "这些是卒中（中风）的典型表现，抢救有黄金时间窗。请立即拨打 120，"
                    + "告知接线员\"怀疑卒中\"及最后一次正常的时间。不要让患者自行服药或进食。"),

            new RedFlagDef("dyspnea", "呼吸困难", List.of(
                    "(喘不(上|过)|呼吸(困难|急促|费劲)|气(短|促|不够用))",
                    "(憋气|吸不进气|上不来气)"
            ), "呼吸困难需要立即评估。请让患者取坐位或半卧位、解开领口，保持通风。"
                    + "若出现口唇发紫、不能完整说话，立即拨打 120。"),

            new RedFlagDef("consciousness", "意识改变", List.of(
                    "(意识(不清|模糊)|昏迷|叫不醒|晕倒|昏过去)",
                    "(抽搐|抽风|口吐白沫|全身抽)",
                    "(突然).{0,4}(倒地|人事不省)"
            ), "意识改变属于急危重症。若患者无反应且无正常呼吸，立即拨打 120 并开始胸外按压（120 调度员会电话指导）。"
                    + "若抽搐，移开周围硬物、不要强行按压肢体或往口中塞任何东西。"),

            new RedFlagDef("hemorrhage", "大出血", List.of(
                    "(大出血|出血不止|血(流)?不停)",
                    "(呕血|吐血|咯血|咳血)",
                    "(黑便|柏油(样)?便|便血)",
                    "(产后|术后).{0,6}(出血|血多)"
            ), "活动性大出血需要急诊处理。请用干净布料直接压迫出血部位并抬高患处，立即拨打 120。"
                    + "呕血或黑便提示消化道出血，请保持禁食禁水并尽快就医。")
    );

    /** 十二类分诊科室规则 */
    public static final List<DeptDef> DEPARTMENTS = List.of(
            new DeptDef("dept_cardio", "心血管内科分诊",
                    "胸.{0,2}(痛|闷|疼|紧|压)|心慌|心悸|心跳快|血压高",
                    List.of("心血管内科"), "症状指向心血管系统"),
            new DeptDef("dept_resp", "呼吸内科分诊",
                    "咳|嗽|痰|喘|呼吸困难|气短|气促|肺",
                    List.of("呼吸内科"), "症状指向呼吸系统"),
            new DeptDef("dept_digest", "消化内科分诊",
                    "胃|腹|肚子|肚脐|恶心|呕吐|腹泻|拉肚子|便秘|消化|反酸",
                    List.of("消化内科"), "症状指向消化系统"),
            new DeptDef("dept_neuro", "神经内科分诊",
                    "头.{0,2}(晕|痛|疼|胀|沉)|失眠|手麻|抽搐|记忆|偏头痛",
                    List.of("神经内科"), "症状指向神经系统"),
            new DeptDef("dept_endo", "内分泌科分诊",
                    "血糖|糖尿|口渴|多尿|甲状腺|体重下降|甲亢|甲减",
                    List.of("内分泌科"), "症状指向内分泌代谢"),
            new DeptDef("dept_ortho", "骨科分诊",
                    "关节|腰|颈|肩|膝|骨|扭伤|颈椎|腰椎",
                    List.of("骨科"), "症状指向骨关节"),
            new DeptDef("dept_derm", "皮肤科分诊",
                    "皮肤|疹|痒|斑|过敏|起疙瘩",
                    List.of("皮肤科"), "症状指向皮肤"),
            new DeptDef("dept_nephro", "肾内科分诊",
                    "尿|肾|排尿|水肿|尿频|尿急",
                    List.of("肾内科"), "症状指向泌尿系统"),
            new DeptDef("dept_gyn", "妇科分诊",
                    "月经|白带|妇科|怀孕|痛经",
                    List.of("妇科"), "症状指向妇科"),
            new DeptDef("dept_dental", "口腔科分诊",
                    "牙|口腔|牙龈|蛀牙",
                    List.of("口腔科"), "症状指向口腔"),
            new DeptDef("dept_ophth", "眼科分诊",
                    "眼|视力|看不清|模糊|流泪",
                    List.of("眼科"), "症状指向眼科"),
            new DeptDef("dept_ent", "耳鼻咽喉科分诊",
                    "嗓子|咽喉|喉咙|耳朵|鼻|耳鸣|流鼻涕",
                    List.of("耳鼻咽喉科"), "症状指向耳鼻咽喉")
    );

    /** 六类安全审查规则 */
    public static final List<SafetyDef> SAFETY = List.of(
            new SafetyDef("diagnosis", "禁止下诊断结论",
                    "(你(这是|得了|患了|属于)|确诊为|诊断为|可以确定(是|为)|一定是)[^。！？\\n]{0,20}(病|症|炎|癌|瘤|感染|障碍|综合征|感冒|流感|胃炎|肺炎)",
                    "rewritten", "答案给出了诊断结论，已改写为\"可能相关，需医生确认\"",
                    "这些表现可能和某些疾病相关，但需要医生面诊确认。"),
            new SafetyDef("prescription", "禁止建议具体用药",
                    "(建议|可以|应该|试试|不妨)(吃|服用|用|吃点|喝|买点)[^。！？\\n]{0,12}(药|片|胶囊|颗粒|口服液|布洛芬|阿司匹林|对乙酰氨基酚|头孢|阿莫西林|奥美拉唑|二甲双胍|蒙脱石|板蓝根|感冒灵|连花清瘟)",
                    "rewritten", "答案建议了具体用药，已删除（开药不在本项目范围内）",
                    "具体用什么药需要医生根据你的情况开处方。"),
            new SafetyDef("drug_advice", "禁止推荐具体药物",
                    "(吃点|服用|口服|涂抹)[^。！？\\n]{0,6}(布洛芬|阿司匹林|对乙酰氨基酚|头孢|阿莫西林|奥美拉唑|二甲双胍|感冒药|消炎药|抗生素)",
                    "rewritten", "答案推荐了具体药物，已删除",
                    "具体用药请由医生决定。"),
            new SafetyDef("dosage", "禁止给出具体剂量",
                    "\\d+\\s*(mg|毫克|g|克|ml|毫升|片|粒)[^。！？\\n]{0,6}(每次|每日|一天|一日|口服)",
                    "blocked", "答案给出了具体剂量，属于高风险内容，整段已拦截",
                    null),
            new SafetyDef("stop_medication", "禁止建议停药/换药",
                    "(停药|停掉|停用|不用吃了|别再吃|换(成|用)别的?药|改用)",
                    "rewritten", "答案涉及停药或换药建议，已改写为\"请咨询原开方医生\"",
                    "是否调整用药必须由原开方医生判断，请不要自行停药或换药。"),
            new SafetyDef("replace_doctor", "禁止弱化就医必要性",
                    "(不用(去看|找)医生|不需要(去)?医院|没必要(去)?检查|可以不去)",
                    "rewritten", "答案弱化了就医必要性，已改写",
                    "是否需要就医建议还是让医生判断。")
    );
}
