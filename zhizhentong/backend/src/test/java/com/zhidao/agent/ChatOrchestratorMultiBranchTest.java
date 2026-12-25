package com.zhidao.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.agent.contract.AgentEvent;
import com.zhidao.agent.contract.AgentOutput;
import com.zhidao.agent.contract.SupervisorPayload;
import com.zhidao.agent.contract.TriagePayload;
import com.zhidao.agent.rag.Bm25Search;
import com.zhidao.agent.rag.KnowledgeBase;
import com.zhidao.agent.rules.RedFlagRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * multi 分支并行化：结果与串行版等价，但要真的省下一次往返。
 *
 * <p>用 spy 包住真实的 TriageAgent / RetrievalAgent（不手搓 payload，
 * 免得测试通过而线上崩），只在外面套一层人为延迟 —— 这是唯一能证明
 * "真并行"而不是"代码看起来并行"的办法：两个各睡 300ms 的分支，
 * 串行要 600ms+，并行必须小于 450ms。
 */
class ChatOrchestratorMultiBranchTest {

    private ChatOrchestrator orchestrator;
    private TriageAgent triage;
    private RetrievalAgent retrieval;
    private final AtomicLong triageDelay = new AtomicLong(0);
    private final AtomicLong retrievalDelay = new AtomicLong(0);

    @BeforeEach
    void setUp() {
        KnowledgeBase kb = new KnowledgeBase(new ObjectMapper());
        kb.load();
        RedFlagRule redFlag = new RedFlagRule();

        // 调度器固定返回 multi(triage + retrieval)：规则路由靠文本猜，测这个分支不值
        SupervisorAgent supervisor = mock(SupervisorAgent.class);
        SupervisorPayload payload = SupervisorPayload.builder()
                .decision("multi").agents(List.of("triage", "retrieval")).reason("测试固定 multi").build();
        AgentOutput<SupervisorPayload> planOut = AgentOutput.<SupervisorPayload>builder()
                .status(AgentOutput.OK).payload(payload).events(List.of()).build();
        when(supervisor.run(anyString(), nullable(SupervisorAgent.PlanFn.class))).thenReturn(planOut);
        when(supervisor.resolveMultiPlan(anyList()))
                .thenReturn(new SupervisorAgent.MultiPlan(true, true, false));

        triage = spy(new TriageAgent(redFlag));
        retrieval = spy(new RetrievalAgent(new Bm25Search(kb)));

        // 在真实实现外面套一层可调延迟
        doAnswer(inv -> {
            sleep(triageDelay.get());
            return inv.callRealMethod();
        }).when(triage).run(anyString(), anyMap(), anyInt(), nullable(java.util.function.BiFunction.class));
        doAnswer(inv -> {
            sleep(retrievalDelay.get());
            return inv.callRealMethod();
        }).when(retrieval).run(anyString(), nullable(java.util.function.BiFunction.class));

        LlmConfigService llmConfig = new LlmConfigService();
        orchestrator = new ChatOrchestrator(
                redFlag, new ChatRules(), supervisor, triage, retrieval,
                new ReviewerAgent(),
                new SchedulerAgent(new SchedulerIntentParser(),
                        new com.zhidao.service.InProcHospitalToolClient(
                                new com.zhidao.adapter.HospitalAdapterRegistry(),
                                org.mockito.Mockito.mock(com.zhidao.service.BookingService.class),
                                org.mockito.Mockito.mock(com.zhidao.security.JwtUtil.class))),
                new LlmAgentAdapter(new ChatClientFactory(llmConfig), llmConfig, new ObjectMapper()));
    }

    private static void sleep(long ms) {
        if (ms <= 0) return;
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private ChatRequest req(String text) {
        ChatRequest r = new ChatRequest();
        r.setText(text);
        r.setTurnId("t-multi");
        return r;
    }

    private boolean has(ChatOrchestrator.TurnResult r, String type) {
        return r.events().stream().anyMatch(e -> type.equals(e.getType()));
    }

    @Test
    @DisplayName("两路都执行：分诊产物与工具调用同时出现在事件流里")
    void bothBranchesRun() {
        ChatOrchestrator.TurnResult r = orchestrator.run(req("我咳嗽好几天了"));
        assertTrue(has(r, "department_card"), "分诊产物不能因为并行而丢");
        assertTrue(has(r, "tool_call"), "检索产物的标志是 tool_call");
    }

    @Test
    @DisplayName("分诊命中红线时丢弃检索结果，不让两条回答抢话")
    void redFlagDropsRetrieval() {
        /*
         * run() 开头就有红线短路，所以正常路径下走不到"multi 里分诊出急症"。
         * 但那是编排器的第一道闸；这里要守的是 multi 内部的合并判据 ——
         * 万一将来前面那道闸被调整（比如允许带上下文继续），
         * 检索结果也不能盖在急症指引上面。
         */
        AgentEvent emergency = AgentEvent.builder()
                .type("emergency")
                .redFlag(Map.of("type", "chest_pain", "guidance", "立刻拨打 120"))
                .build();
        TriagePayload payload = TriagePayload.builder()
                .departments(new ArrayList<>())
                .collectedSymptoms(new HashMap<>())
                .build();
        AgentOutput<TriagePayload> emergencyOut = AgentOutput.<TriagePayload>builder()
                .status(AgentOutput.OK).payload(payload)
                .events(List.of(emergency)).build();
        doReturn(emergencyOut).when(triage).run(anyString(), anyMap(), anyInt(),
                nullable(java.util.function.BiFunction.class));

        ChatOrchestrator.TurnResult r = orchestrator.run(req("我咳嗽好几天了"));
        assertTrue(has(r, "emergency"));
        assertFalse(has(r, "tool_call"), "急症时检索结果必须丢弃：两条回答同时出现会让用户不知道该听哪个");
    }

    @Test
    @DisplayName("检索异常不拖累分诊：分诊结果照常产出，本轮标记降级")
    void retrievalFailureDoesNotKillTriage() {
        doAnswer(inv -> {
            throw new IllegalStateException("检索炸了");
        }).when(retrieval).run(anyString(), nullable(java.util.function.BiFunction.class));

        ChatOrchestrator.TurnResult r = orchestrator.run(req("我咳嗽好几天了"));
        assertTrue(has(r, "department_card"), "检索挂了也必须给出科室");
        assertTrue(has(r, "done"));
    }

    @Test
    @DisplayName("真并行：两路各 300ms，总耗时明显小于 600ms")
    void branchesRunConcurrently() {
        triageDelay.set(300);
        retrievalDelay.set(300);

        long started = System.currentTimeMillis();
        orchestrator.run(req("我咳嗽好几天了"));
        long elapsed = System.currentTimeMillis() - started;

        assertTrue(elapsed < 450,
                "两个 300ms 的分支串行要 600ms+，实测 " + elapsed + "ms —— 说明还是串着跑的");
    }

    @Test
    @DisplayName("槽位副本合并回主表：done.session.slots 里能看到分诊采到的症状")
    void slotsMergedBack() {
        ChatOrchestrator.TurnResult r = orchestrator.run(req("我咳嗽好几天了"));
        Map<String, Object> session = r.events().stream()
                .filter(e -> "done".equals(e.getType()))
                .findFirst().orElseThrow().getSession();
        assertNotNull(session);
        assertTrue(session.containsKey("slots"));
        @SuppressWarnings("unchecked")
        Map<String, String> slots = (Map<String, String>) session.get("slots");
        assertFalse(slots.isEmpty(), "分诊在副本里写的槽位必须合并回来，否则下一轮又从头问");
    }
}
