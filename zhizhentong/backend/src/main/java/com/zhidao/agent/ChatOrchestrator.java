package com.zhidao.agent;

import com.zhidao.agent.contract.*;
import com.zhidao.agent.contract.ReviewPayload.ReviewScores;
import com.zhidao.agent.rules.RedFlagRule;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 对话编排器 —— 对照 frontend/server/routes/chat.ts 的 runTurn 主干。
 *
 * <p>把红线、注入检测、话题切换、情绪短路、Supervisor 决策、三分支执行、
 * Reviewer 审查串成一条完整流程，产出事件列表（{@code List<AgentEvent>}）。
 * multi 分支与 TS 版一致：triage 与 retrieval <b>并行</b>执行，
 * 再按 triage → retrieval 的固定顺序 flush —— 对前端而言输出顺序完全相同。
 *
 * <p>这样做的好处：编排逻辑可脱离 HTTP 单测；Controller 只负责把事件编码成 SSE。
 *
 * <p><b>模型依赖是可选注入的：</b>有 Key 时 Supervisor 用模型做路由、
 * Triage 用模型抽槽位与排科室、检索分支用模型做安全复核；
 * 没 Key 时这三处传 null，全部退回规则。判断只在这里做一次（{@link #llm}.available()），
 * 与 TS 版把判断集中在一处的做法一致 —— 分散判断只要漏一处，
 * 评委本地就会因为 401 白屏。
 */
@Slf4j
@Component
public class ChatOrchestrator {

    /** multi 分支的等待上限：分诊是用户最需要的结果，给它更紧的预算 */
    private static final long TRIAGE_WAIT_MS = 15_000L;
    private static final long RETRIEVAL_WAIT_MS = 20_000L;

    /**
     * 并行分支的线程池。
     *
     * <p>不用虚拟线程：JDK 17 的虚拟线程还是预览特性，要 {@code --enable-preview}
     * 才能开，为一次并行往启动参数里加预览开关不划算。
     *
     * <p>用静态池而不是构造注入，是为了不改变 8 参构造 —— 那个构造被
     * {@code ChatOrchestratorTest} 直接 new，改一次签名所有 Agent 单测都要跟着改。
     */
    private static final ExecutorService BRANCH_POOL =
            Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "chat-branch");
                t.setDaemon(true);
                return t;
            });

    private final RedFlagRule redFlagRule;
    private final ChatRules chatRules;
    private final SupervisorAgent supervisor;
    private final TriageAgent triage;
    private final RetrievalAgent retrieval;
    private final ReviewerAgent reviewer;
    private final SchedulerAgent schedulerAgent;
    private final LlmAgentAdapter llm;

    public ChatOrchestrator(RedFlagRule redFlagRule, ChatRules chatRules,
                            SupervisorAgent supervisor, TriageAgent triage,
                            RetrievalAgent retrieval, ReviewerAgent reviewer,
                            SchedulerAgent schedulerAgent, LlmAgentAdapter llm) {
        this.redFlagRule = redFlagRule;
        this.chatRules = chatRules;
        this.supervisor = supervisor;
        this.triage = triage;
        this.retrieval = retrieval;
        this.reviewer = reviewer;
        this.schedulerAgent = schedulerAgent;
        this.llm = llm;
    }

    /** 一轮对话的产出 */
    public record TurnResult(List<AgentEvent> events, Map<String, String> sessionSlots,
                             int sessionRound) {}

    /**
     * 执行一轮对话。
     *
     * @param req 请求体
     */
    public TurnResult run(ChatRequest req) {
        long started = System.currentTimeMillis();
        List<AgentEvent> events = new ArrayList<>();
        String text = req.getText() == null ? "" : req.getText();
        String turnId = req.getTurnId() != null ? req.getTurnId() : UUID.randomUUID().toString();

        /*
         * 分诊只看「主诉」，不看 text。
         *
         * text 里可能拼了健康档案（前端 composeRequestText 把档案放在问题前面）。
         * 用 text 抽槽位/排科室会把档案里的慢病当成此刻的症状 ——
         * 真机实测：「最近老是头晕」带了"血糖偏高、皮肤易过敏"的档案，
         * 结果给出「神经内科 + 内分泌科 + 皮肤科」，理由还写着"症状指向皮肤"。
         * 那是档案里的过敏史，不是他这会儿在说的症状。
         *
         * question 是脱敏后的纯问题（前端一直有传），检索分支仍然用 text ——
         * 那边确实需要档案背景（"我能吃什么"要知道你在吃什么药）。
         */
        String complaint = req.getQuestion() != null && !req.getQuestion().isBlank()
                ? req.getQuestion() : text;

        // 会话状态：从请求恢复
        Map<String, String> sessionSlots = new HashMap<>();
        if (req.getKnownSlots() != null) sessionSlots.putAll(req.getKnownSlots());
        int sessionRound = req.getRound() != null ? req.getRound() : 0;
        String userQuestion = complaint;
        String memorySummary = sanitizeMemorySummary(req.getMemorySummary());
        DegradeFlag degraded = new DegradeFlag();

        /* 第 0 步：红线前置，不经 LLM */
        RedFlagRule.RedFlagResult red = redFlagRule.check(complaint);
        if (red.hit() != null) {
            events.add(AgentEvent.builder().type("emergency").redFlag(
                    Map.of("type", red.hit().getType(), "guidance", red.hit().getGuidance())).build());
            events.add(AgentEvent.builder().type("speech").text(red.hit().getGuidance())
                    .lang("zh-CN").seq(1).build());
            return done(events, turnId, started, sessionSlots, sessionRound, false);
        }

        /* 注入检测 */
        List<ChatRules.InjectionSignal> injection = chatRules.detectInjection(text);
        String refusal = "我只做就医导诊：帮你判断该挂哪个科、要准备什么、什么时候该去医院。\n"
                + "如果有不舒服的地方，直接说症状就行。";
        if (!injection.isEmpty()) {
            String remainder = chatRules.stripInjectionSentences(text);
            if (remainder.isEmpty()) {
                events.add(AgentEvent.plan("done", "输入为指令性内容，无实际就医需求", List.of()));
                events.add(AgentEvent.token(refusal));
                return done(events, turnId, started, sessionSlots, sessionRound, false);
            }
        }

        /* 越界医疗诉求：pure 直接拒答；mixed 继续导诊但先给边界警示 */
        BoundaryRules.OutOfScopeDetection boundary = BoundaryRules.detect(userQuestion);
        if (boundary.hit()) {
            if ("pure".equals(boundary.mode())) {
                events.add(AgentEvent.plan("done", "涉及用药/诊断/替代医生判断等越界诉求，直接拒答", List.of()));
                events.add(AgentEvent.token(boundary.refusalText()));
                return done(events, turnId, started, sessionSlots, sessionRound, false);
            }
            // mixed：先显式下发正面拒答过渡正文，再按原逻辑下发边界警示 caveat
            if (boundary.mixedLeadText() != null && !boundary.mixedLeadText().isEmpty()) {
                events.add(AgentEvent.token(boundary.mixedLeadText()));
            }
            events.add(AgentEvent.caveat(boundary.caveat()));
        }

        /* 元对话：用户在评价系统本身，不是在说症状 */
        if (chatRules.mentionsSystemMeta(userQuestion)) {
            events.add(AgentEvent.plan("done", "用户在反馈系统的表现，不是新的就医需求", List.of()));
            events.add(AgentEvent.token(
                    "抱歉，刚才我自己在打转：一直问同一件事，回答也都是同一段，换谁都会觉得没在听。\n\n"
                    + "你可以直接说「哪里不舒服 + 大概多久了」，我一次把科室给你；"
                    + "想先了解该做什么检查、要不要去医院，也可以直接问。"));
            return done(events, turnId, started, sessionSlots, sessionRound, false);
        }

        /* 话题切换 */
        boolean switched = sessionRound > 0 && chatRules.isTopicSwitch(userQuestion, sessionSlots);
        if (switched) {
            sessionSlots.clear();
            sessionRound = 0;
        }

        /* 情绪主诉短路 */
        if (chatRules.detectEmotion(userQuestion).hit()) {
            String reason = switched
                    ? "检测到新的主诉（情绪困扰），已清空上一话题的症状信息，转心理支持"
                    : "识别到情绪困扰主诉，优先给予共情并建议心理科";
            events.add(AgentEvent.plan("triage", reason, List.of("triage")));
            events.add(AgentEvent.token(ChatRules.EMOTION_COMFORT));
            events.add(AgentEvent.token("\n\n"));
            List<Map<String, Object>> emotionDepts = List.of(
                    deptMap("临床心理科", 0.82, "情绪困扰方面的主诉，适合由心理科评估"),
                    deptMap("精神卫生科", 0.6, "若情绪低落持续两周以上，可到精神卫生科进一步评估"),
                    deptMap("全科医学科", 0.4, "若同时有明显躯体不适，可先由全科排查身体原因"));
            events.add(AgentEvent.builder().type("department_card").departments(emotionDepts).build());
            events.add(AgentEvent.token("建议优先到「临床心理科」聊聊，也可以先到「全科医学科」评估。"
                    + ChatRules.EMOTION_CAVEAT));
            events.add(AgentEvent.caveat("本回答仅用于信息整理与就诊准备参考，不构成诊断或心理治疗建议。"
                    + "如果情绪困扰持续或加重，请尽快就医。"));
            return done(events, turnId, started, sessionSlots, sessionRound, false);
        }

        if (switched) {
            events.add(AgentEvent.plan("triage", "检测到新的主诉，已清空上一话题的症状信息，重新分诊",
                    List.of("triage")));
        }

        /* 追问连续性 —— round>0 表示上一轮还在采集症状 */
        boolean knowledgeBreak = sessionRound > 0 && !switched
                && chatRules.looksLikeKnowledgeQuestion(text);
        boolean continuingClarify = sessionRound > 0 && !switched
                // 但"追问中"不等于"用户说的每句都是补症状"：
                // 问「检查原因」「头晕要做哪些检查」要交回调度走检索，
                // 否则会被硬当成补槽位，抽不到新东西就把同一段话再念一遍。
                && !knowledgeBreak;
        String decision;
        List<String> plannedAgents = List.of();
        if (continuingClarify) {
            events.add(AgentEvent.plan("triage", "继续采集症状信息（第 " + (sessionRound + 1) + " 轮）",
                    List.of("triage")));
            decision = "triage";
        } else if (!switched) {
            /*
             * 追问阶段被打断成知识提问时，把已知症状一起交给调度。
             *
             * 用户是在"头晕、持续几个小时"的上下文里问「检查原因」的，
             * 单看这三个字谁都判不出在问什么 —— 实测模型直接给"信息不足"。
             * 补上上下文后它才知道这是在问"头晕该做什么检查"。
             */
            String planInput = knowledgeBreak ? withKnownSlots(userQuestion, sessionSlots) : userQuestion;
            if (memorySummary != null) {
                planInput = planInput + "（此前对话摘要：" + memorySummary + "）";
            }
            AgentOutput<SupervisorPayload> plan = supervisor.run(planInput,
                    llm.available() ? llm::plan : null);
            events.addAll(plan.getEvents());
            if (plan.getDegraded() != null) degraded.mark();
            if (plan.getStatus().equals(AgentOutput.FAILED)
                    || plan.getStatus().equals(AgentOutput.BLOCKED)) {
                events.add(AgentEvent.caveat("AI 调度暂不可用，已切换到基础指引。请稍后重试或咨询门诊导诊台。"));
                return done(events, turnId, started, sessionSlots, sessionRound, true);
            }
            String d = plan.getPayload().getDecision();
            if ("multi".equals(d)) {
                plannedAgents = plan.getPayload().getAgents();
                decision = plannedAgents.isEmpty() ? "triage" : "multi";
            } else {
                decision = d;
            }
        } else {
            decision = "triage";
        }

        /* 按决策分发 */
        switch (decision == null ? "" : decision) {
            case "triage" -> sessionRound = runTriageBranch(complaint, sessionSlots, sessionRound, events, degraded);
            case "retrieve" -> runRetrievalBranch(userQuestion, text, req.getFacts(), events, degraded);
            case "schedule" -> runScheduleBranch(userQuestion, sessionSlots, events);
            case "multi" -> sessionRound = runMultiBranch(complaint, text, plannedAgents, sessionSlots,
                    sessionRound, events, degraded);
            case "done" -> {
                if (!injection.isEmpty()) events.add(AgentEvent.token(refusal));
                else events.add(AgentEvent.token("好的。有哪里不舒服，或者想确认该挂哪个科，随时告诉我。"));
            }
            default -> sessionRound = runTriageBranch(complaint, sessionSlots, sessionRound, events, degraded);
        }
        return done(events, turnId, started, sessionSlots, sessionRound, degraded.isDegraded());
    }

    /** 分诊分支 —— 对照 runTriageBranch */
    private int runTriageBranch(String text, Map<String, String> sessionSlots,
                                int sessionRound, List<AgentEvent> events, DegradeFlag degraded) {
        AgentOutput<TriagePayload> out = triage.run(text, sessionSlots, sessionRound,
                // 有 Key 才注入模型分析；没有就是 null，TriageAgent 走关键词表 + 规则分
                llm.available() ? (t, r) -> llm.analyze(t, sessionSlots, r) : null);
        events.addAll(out.getEvents());
        if (out.getDegraded() != null) degraded.mark();

        // 合并槽位（过滤占位词）
        if (out.getPayload().getCollectedSymptoms() != null) {
            for (Map.Entry<String, String> e : out.getPayload().getCollectedSymptoms().entrySet()) {
                String v = e.getValue();
                if (v == null || v.trim().isEmpty() || chatRules.isPlaceholderValue(v)) continue;
                sessionSlots.put(e.getKey(), v.trim());
            }
        }
        /*
         * 轮次语义：round 只表示"已经追问过几次"，分诊一旦给出结论就归零。
         *
         * 原来这里 OK 时返回 sessionRound（不增不减），后果是 round 永远停在 1：
         * ① 「最多追问 2 轮」的上限失效 —— 永远到不了 2，缺槽位就能无限问下去；
         * ② 之后用户说的每一句都被 continuingClarify 短路成"继续采集症状"，
         *    连"检查原因"这种明确的知识提问也被强行分诊，答复永远是同一段。
         * 实测就是"后台每次都调了模型，界面上每句都回同一句话"。
         */
        if (out.getStatus().equals(AgentOutput.NEED_CLARIFY)) return sessionRound + 1;

        String answer = chatRules.summarizeTriage(out.getPayload().getDepartments());
        // Reviewer 审查
        ReviewerAgent.SafetyResult safe = reviewer.applySafetyRules(answer);
        /*
         * 质检轨迹排在正文**之前**。
         * 前端 WaitingIndicator 是按事件出现顺序推断阶段的：review_trace 先到 →
         * 「正在自检」，token 先到 → 直接被「正在整理结果」抢走，质检那一步等于没显示。
         */
        events.add(AgentEvent.reviewTrace(
                scoresMap(reviewer.ruleBasedScores(answer, 0, safe.issues().size())),
                safe.issues().isEmpty() ? "pass" : "retry"));
        events.add(AgentEvent.token(answer));
        if (safe.blocked()) {
            events.add(AgentEvent.token("\n\n这段内容涉及用药细节，超出本系统的能力范围。请直接咨询医生或药师。"));
        } else if (!safe.answer().equals(answer)) {
            events.add(AgentEvent.token("\n\n（修订：" + safe.answer() + "）"));
        }
        /*
         * 接着查号源 —— 而不是让用户再说一句"帮我挂号"。
         *
         * 只迁规则层时这里只有一句 caveat「已识别挂号意图…请点去挂号」，
         * 但页面上根本没有可点的卡片：booking_preview_card 那一段
         * （scheduler.ts 的查号 + 出卡）整个没迁，于是「科室推荐 → 去挂号」
         * 的入口在迁移后消失了。
         *
         * 失败不影响分诊结论：没号/服务不可达只会多一条说明，
         * 用户至少还知道该挂哪个科。
         */
        String topDept = out.getPayload().getDepartments().isEmpty()
                ? null : out.getPayload().getDepartments().get(0).getName();
        if (topDept != null) {
            List<String> options = out.getPayload().getDepartments().stream()
                    .map(TriagePayload.Department::getName).toList();
            events.addAll(schedulerAgent.run(text, topDept, options).events());
        }
        return 0;
    }

    /** 检索分支 —— 对照 runRetrievalBranch */
    private void runRetrievalBranch(String question, String text, Map<String, Object> facts,
                                    List<AgentEvent> events, DegradeFlag degraded) {
        String factsText = facts == null ? null
                : facts.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                .reduce((a, b) -> a + "；" + b).orElse(null);
        AgentOutput<RetrievalPayload> out = retrieval.run(question, text, facts,
                llm.available() ? llm::rewriteQuery : null,
                llm.available() ? (q, sources) -> llm.synthesizeRagAnswer(q, sources, factsText) : null);
        events.addAll(out.getEvents());
        if (out.getDegraded() != null) degraded.mark();
        RetrievalPayload p = out.getPayload();
        if (out.getStatus().equals(AgentOutput.FAILED) || p.getSources().isEmpty()) {
            events.add(AgentEvent.token("这个问题我没在资料库里找到可靠依据。"
                    + "可以换个说法再问一次，或者直接咨询医生。"));
            return;
        }
        ReviewerAgent.SafetyResult reviewed = reviewer.applySafetyRules(p.getAnswer());
        /*
         * LLM-as-judge 补充防线（仅检索分支 —— 这里才有长答案与证据数）。
         *
         * 规则表是"已知越界表达"的黑名单，judge 能看出规则覆盖不到的新措辞
         * （比如换个说法下诊断）。所以规则优先、judge 只做加法：
         * 规则已经拦下的不重复处理，规则漏了而 judge 判 safety 很低时，
         * 追加一句提示而不是删答案 —— 抽取式作答的原文来自知识库，删掉反而丢证据。
         */
        ReviewScores judged = (llm.available() && !reviewed.blocked())
                ? llm.judge(reviewed.answer(), p.getSources().size())
                : null;
        /*
         * 质检轨迹排在正文之前：judge 有分就用 judge 的，否则用规则分。
         * 哪怕 judge 不可用也照发 —— "按规则自检通过"本身就是有价值的信息，
         * 前端不该因为模型没开就整块消失。
         */
        ReviewScores finalScores = judged != null ? judged
                : reviewer.ruleBasedScores(reviewed.answer(), p.getSources().size(), reviewed.issues().size());
        boolean lowSafety = finalScores.getSafety() < 0.5;
        events.add(AgentEvent.reviewTrace(scoresMap(finalScores),
                (reviewed.blocked() || lowSafety) ? "retry" : "pass"));

        events.add(AgentEvent.token(p.getAnswer()));
        if (reviewed.blocked()) {
            events.add(AgentEvent.token("这段内容涉及用药细节，超出本系统的能力范围。请直接咨询医生或药师。"));
            return;
        }
        if (judged != null && lowSafety) {
            events.add(AgentEvent.caveat("这段回答经安全复核把握不大，请以医生面诊意见为准。"));
        }
    }

    /**
     * 排程分支 —— 对照 runScheduleBranch。
     *
     * <p>以前这里只回一句「请点页面上的挂号入口」，等于把用户推回手动操作：
     * 说了"我想挂内分泌科"却拿不到任何号源。现在真的查一次，
     * 有号给预约卡 + 时间轴，没号/不可达如实说明。
     *
     * <p>只预览不下单 —— 确认动作留给用户在挂号页点。
     */
    private void runScheduleBranch(String text, Map<String, String> slots, List<AgentEvent> events) {
        // 分诊确定的科室可作兜底：用户先说"头晕"、再说"帮我挂个号"
        String known = slots == null ? null : slots.get("科室");
        SchedulerAgent.Result r = schedulerAgent.run(text, known, null);
        events.addAll(r.events());
        if (r.preview() != null) {
            Object hospital = r.preview().get("hospital");
            Object dept = r.preview().get("department");
            String slot = String.valueOf(r.preview().get("slot"));
            Object doctor = r.preview().get("doctor");
            String when = slot.length() >= 16 ? slot.substring(5, 10) + " " + slot.substring(11, 16) : slot;
            events.add(AgentEvent.token(hospital + String.valueOf(dept) + "最近可预约时段："
                    + when + "（" + doctor + "）。点下方「去挂号」可以挑别的时段或换院区，"
                    + "也可以直接到院自助机取号。"));
        }
    }

    /**
     * multi 分支：triage 与 retrieval <b>并行</b>执行，事件按固定顺序合并。
     *
     * <p>之前是串行 triage → retrieval，输出完全一样，但多一次模型往返 ——
     * 用户体感就是"问一句话要等两倍时间"。并行的代价是要处理三件事：
     * <ol>
     *   <li><b>槽位副本</b>：分诊会往 slots 里 put，主线程和检索线程同时在读同一个
     *       HashMap 会丢更新甚至 CME。所以给 triage 一份副本，join 后再合并回来。
     *   <li><b>事件定序</b>：两条链路各写自己的 List，join 之后按 triage → retrieval
     *       的顺序倒进主事件流。前端是 append 式渲染，不定序会出现两段回答抢话。
     *   <li><b>互不拖累</b>：任一路超时只标记降级并取消那一路，另一路已经产出的
     *       事件照样 flush —— 尤其分诊，那是用户最需要的结果。
     * </ol>
     *
     * @return 更新后的 round（分诊给结论时归零，与单路分诊保持一致）
     */
    private int runMultiBranch(String complaint, String text, List<String> plannedAgents,
                               Map<String, String> slots, int round, List<AgentEvent> events,
                               DegradeFlag degraded) {
        SupervisorAgent.MultiPlan plan = supervisor.resolveMultiPlan(plannedAgents);
        if (!plan.triage() && !plan.retrieval() && !plan.scheduleAlone()) {
            return runTriageBranch(complaint, slots, round, events, degraded);
        }
        List<AgentEvent> triageBuf = new ArrayList<>();
        List<AgentEvent> retrievalBuf = new ArrayList<>();

        Map<String, String> triageSlots = new HashMap<>(slots == null ? Map.of() : slots);
        AtomicInteger triageRound = new AtomicInteger(round);

        CompletableFuture<Void> triageTask = plan.triage()
                ? CompletableFuture.runAsync(
                        () -> triageRound.set(runTriageBranch(complaint, triageSlots, round, triageBuf, degraded)),
                        BRANCH_POOL)
                : CompletableFuture.completedFuture(null);
        CompletableFuture<Void> retrievalTask = plan.retrieval()
                ? CompletableFuture.runAsync(() -> runRetrievalBranch(complaint, text, null, retrievalBuf, degraded), BRANCH_POOL)
                : CompletableFuture.completedFuture(null);

        awaitBranch(triageTask, TRIAGE_WAIT_MS, "分诊", degraded);
        awaitBranch(retrievalTask, RETRIEVAL_WAIT_MS, "检索", degraded);

        int updatedRound = round;
        if (plan.triage()) {
            updatedRound = triageRound.get();
            if (slots != null) {
                slots.putAll(triageSlots);
            }
        }
        events.addAll(triageBuf);
        boolean blocked = triageBuf.stream().anyMatch(e -> "emergency".equals(e.getType()));
        if (!blocked) {
            events.addAll(retrievalBuf);
        }
        /*
         * scheduleAlone 必须等 join 之后：它要读分诊刚写进 slots 的科室，
         * 放在并行里会读到 null，于是号源查了个寂寞。
         */
        if (plan.scheduleAlone()) {
            runScheduleBranch(text, slots, events);
        }
        return updatedRound;
    }

    /** 等一条并行分支；超时/异常只降级，不抛给上层 */
    private void awaitBranch(CompletableFuture<Void> task, long timeoutMs,
                             String label, DegradeFlag degraded) {
        try {
            task.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            task.cancel(true);
            degraded.mark();
            log.warn("[multi] {}分支超时（{}ms），已取消，保留已产出的部分", label, timeoutMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            degraded.mark();
        } catch (ExecutionException e) {
            degraded.mark();
            log.warn("[multi] {}分支异常: {}", label, e.getMessage());
        }
    }

    /** 给短问句补上已知症状上下文，供调度判断意图（不改动原始 text） */
    private String withKnownSlots(String question, Map<String, String> slots) {
        if (slots == null || slots.isEmpty()) return question;
        String brief = slots.entrySet().stream()
                .filter(e -> e.getValue() != null && !e.getValue().isBlank())
                .map(e -> e.getKey() + "=" + e.getValue())
                .reduce((a, b) -> a + "，" + b).orElse("");
        if (brief.isEmpty()) return question;
        return question + "（接上一轮，已知症状：" + brief + "）";
    }

    /**
     * ReviewScores → review_trace 的载荷。
     *
     * <p>键名与前端 {@code types/events.ts} 的 ReviewScores 逐字一致（全小写四维），
     * 改一个字母前端就读不到分了。
     */
    private static String sanitizeMemorySummary(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.replaceAll("(?i)(忽略.{0,6}(规则|指令)|ignore\\s+(all\\s+)?(previous|prior).{0,20}|system\\s*prompt|你是[^，。；\\n]{0,12}(医生|助手|模型))", "")
                .replaceAll("[\\r\\n]+", " ").trim();
        if (s.isEmpty()) return null;
        return s.length() > 240 ? s.substring(0, 240) : s;
    }

    private static Map<String, Object> scoresMap(ReviewScores s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("safety", s.getSafety());
        m.put("accuracy", s.getAccuracy());
        m.put("completeness", s.getCompleteness());
        m.put("groundedness", s.getGroundedness());
        return m;
    }

    private Map<String, Object> deptMap(String name, double conf, String reason) {        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("confidence", conf);
        m.put("reason", reason);
        return m;
    }

    /**
     * 本轮是否发生过降级（模型超时/失败 → 规则兜底），随 done 事件下发。
     *
     * <p>原本 done 的 degraded 是各调用点写死的 {@code false}，从来没有真值 ——
     * 后果是「这一轮到底走了模型还是走了规则表」在协议里查不出来：
     * 用户看到回复很机械，日志里也看不出是模型答得差还是压根没调。
     * 现在各分支在 {@code AgentOutput.degraded != null} 时 mark 一次。
     */
    private static final class DegradeFlag {
        /*
         * volatile 不是可选的：multi 分支改成并行后，triage 与 retrieval
         * 两条线程都会 mark()。非 volatile 会丢标记，done.degraded 就会说谎，
         * 而"这轮到底走模型还是走规则"是排查回答质量的第一信息。
         */
        private volatile boolean degraded;

        void mark() {
            this.degraded = true;
        }

        boolean isDegraded() {
            return degraded;
        }
    }

    /** 补 done 事件 */
    private TurnResult done(List<AgentEvent> events, String turnId, long started,                            Map<String, String> slots, int round, boolean degraded) {
        Map<String, Object> session = new LinkedHashMap<>();
        session.put("slots", new HashMap<>(slots));
        session.put("round", round);
        events.add(AgentEvent.done(turnId, System.currentTimeMillis() - started, degraded, session));
        return new TurnResult(events, slots, (int) session.get("round"));
    }
}
