package com.zhidao.adapter;

import com.zhidao.adapter.sim.HospitalSimulatorController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link HttpHospitalAdapter} 与 {@link HospitalSimulatorController} 真实 HTTP 端到端集成测试。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"zhidao.hospital.sim.timeout-delay-ms=400"}
)
@ActiveProfiles("hospital-sim")
@DisplayName("HttpHospitalAdapter：真实 HTTP 往返、幂等下单/取消与故障重试策略")
class HttpHospitalAdapterTest {

    private static final String APP_KEY = "zhidao-demo";
    private static final String APP_SECRET = "zhidao-sim-secret";
    private static final String DEPT = "心血管内科";

    @LocalServerPort
    private int port;

    @Autowired
    private HospitalSimulatorController simulator;

    @Autowired
    private HospitalAdapterRegistry springRegistry;

    @Autowired
    private Environment environment;

    private HttpHospitalAdapter adapter;
    private String baseUrl;

    @BeforeEach
    void setUp() {
        simulator.resetState();
        baseUrl = "http://localhost:" + port + "/sim/hospital";
        adapter = new HttpHospitalAdapter(
                HospitalAdapterRegistry.DEMO_CODE,
                "浙江大学医学院附属第二医院（解放路院区）（演示）",
                baseUrl,
                APP_KEY,
                APP_SECRET,
                Duration.ofSeconds(2),
                Duration.ofMillis(200),
                2
        );
    }

    @Test
    @DisplayName("默认配置下 zhidao.hospital.mode 默认为 mock，且注册表支持按 http 模式装配")
    void defaultModeIsMockAndHttpModeWiresAdapter() {
        assertThat(environment.getProperty("zhidao.hospital.mode", "mock")).isEqualTo("mock");
        assertThat(springRegistry.mode()).isEqualTo("mock");
        assertThat(springRegistry.of(HospitalAdapterRegistry.DEMO_CODE))
                .isInstanceOf(MockHospitalAdapter.class);

        HospitalAdapterRegistry noArgRegistry = new HospitalAdapterRegistry();
        assertThat(noArgRegistry.mode()).isEqualTo("mock");
        assertThat(noArgRegistry.of(HospitalAdapterRegistry.DEMO_CODE))
                .isInstanceOf(MockHospitalAdapter.class);
        assertThat(noArgRegistry.of(HospitalAdapterRegistry.DEMO_CODE).departments())
                .contains("心血管内科", "神经内科", "呼吸内科", "耳鼻咽喉科", "眼科", "口腔科", "儿科", "临床心理科", "精神卫生科", "皮肤科");
        assertThat(noArgRegistry.of("Z2-BJ").departments())
                .contains("呼吸内科", "耳鼻咽喉科", "产科", "儿科", "临床心理科")
                .doesNotContain("皮肤科");

        HospitalAdapterRegistry httpRegistry = new HospitalAdapterRegistry(
                "http", baseUrl, APP_KEY, APP_SECRET);
        assertThat(httpRegistry.mode()).isEqualTo("http");
        assertThat(httpRegistry.of(HospitalAdapterRegistry.DEMO_CODE))
                .isInstanceOf(HttpHospitalAdapter.class);
        assertThat(httpRegistry.of(HospitalAdapterRegistry.DEMO_CODE).departments())
                .contains("心血管内科", "内分泌科");
    }

    @Test
    @DisplayName("departments() 与 querySlots() 通过真实 HTTP 返回合法科室与号源")
    void departmentsAndQuerySlotsWorkOverHttp() {
        Set<String> depts = adapter.departments();
        assertThat(depts).contains("心血管内科", "神经内科", "内分泌科", "消化内科", "呼吸内科", "耳鼻咽喉科", "眼科", "儿科", "临床心理科", "骨科", "皮肤科", "全科医学科");

        LocalDate date = LocalDate.now().plusDays(1);
        List<HospitalAdapter.Slot> slots = adapter.querySlots(DEPT, date);
        assertThat(slots).isNotEmpty();
        assertThat(slots.get(0).visitTime().toLocalDate()).isEqualTo(date);
        assertThat(slots.get(0).doctorName()).contains(DEPT);
        assertThat(slots.get(0).remaining()).isEqualTo(3);
    }

    @Test
    @DisplayName("同一 requestId 重复 book() 返回同一 externalNo 且只扣减一次剩余号源")
    void bookIsIdempotentByRequestId() {
        LocalDate date = LocalDate.now().plusDays(2);
        LocalDateTime visitTime = adapter.querySlots(DEPT, date).get(0).visitTime();

        String requestId = "idem-req-001";
        HospitalAdapter.BookingResult first = adapter.book(DEPT, visitTime, requestId);
        HospitalAdapter.BookingResult second = adapter.book(DEPT, visitTime, requestId);

        assertThat(first.ok()).isTrue();
        assertThat(first.externalNo()).startsWith("SIM-");
        assertThat(second.ok()).isTrue();
        assertThat(second.externalNo()).isEqualTo(first.externalNo());

        int remainingAfterDuplicate = adapter.querySlots(DEPT, date).stream()
                .filter(s -> s.visitTime().equals(visitTime))
                .findFirst()
                .orElseThrow()
                .remaining();
        assertThat(remainingAfterDuplicate).isEqualTo(2);
    }

    @Test
    @DisplayName("queue 拉取仿真院方实时队列快照")
    void queueQueryWorksOverHttp() {
        LocalDate date = LocalDate.now().plusDays(4);
        LocalDateTime visitTime = adapter.querySlots(DEPT, date).get(0).visitTime();
        HospitalAdapter.BookingResult booked = adapter.book(DEPT, visitTime, "queue-req-001");
        assertThat(booked.ok()).isTrue();

        assertThat(adapter.queryQueue(booked.externalNo()))
                .as("院方支持 /queue 时应返回队列快照")
                .isPresent()
                .get()
                .satisfies(q -> {
                    assertThat(q.queueNo()).startsWith("A");
                    assertThat(q.state()).isEqualTo("WAITING");
                    assertThat(q.room()).contains("诊区");
                });
        assertThat(adapter.queryQueue("SIM-NOT-EXIST")).isEmpty();
    }

    @Test
    @DisplayName("cancel() 重复取消同一单幂等成功，且释放号源仅一次")
    void cancelIsIdempotentOverHttp() {
        LocalDate date = LocalDate.now().plusDays(3);
        LocalDateTime visitTime = adapter.querySlots(DEPT, date).get(0).visitTime();

        HospitalAdapter.BookingResult booked = adapter.book(DEPT, visitTime, "cancel-req-001");
        assertThat(booked.ok()).isTrue();

        HospitalAdapter.BookingResult cancel1 = adapter.cancel(booked.externalNo());
        HospitalAdapter.BookingResult cancel2 = adapter.cancel(booked.externalNo());

        assertThat(cancel1.ok()).isTrue();
        assertThat(cancel2.ok()).isTrue();

        int remainingAfterCancel = adapter.querySlots(DEPT, date).stream()
                .filter(s -> s.visitTime().equals(visitTime))
                .findFirst()
                .orElseThrow()
                .remaining();
        assertThat(remainingAfterCancel).isEqualTo(3);
    }

    @Test
    @DisplayName("故障注入 slot_full（1003/409）：不重试，直接返回号满提示")
    void slotFullDoesNotRetry() {
        LocalDateTime visitTime = LocalDate.now().plusDays(1).atTime(8, 30);
        HttpHospitalAdapter faulty = adapter.withSimFault("slot_full");

        HospitalAdapter.BookingResult res = faulty.book(DEPT, visitTime, "req-slot-full");

        assertThat(res.ok()).isFalse();
        assertThat(res.message()).isEqualTo("该时段号源已满，请换个时间");
        assertThat(simulator.getBookAttemptCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("故障注入 internal（500/5000）：触发 maxRetries 次重试后返回院方不可用提示")
    void internalErrorRetriesThenFailsWithUnavailable() {
        LocalDateTime visitTime = LocalDate.now().plusDays(1).atTime(8, 30);
        HttpHospitalAdapter faulty = adapter.withSimFault("internal");

        HospitalAdapter.BookingResult res = faulty.book(DEPT, visitTime, "req-internal");

        assertThat(res.ok()).isFalse();
        assertThat(res.message()).isEqualTo("院方接口暂时不可用，请稍后重试");
        assertThat(simulator.getBookAttemptCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("故障注入 timeout：触发读超时并按 maxRetries 次重试后返回院方不可用提示")
    void timeoutRetriesThenFailsWithUnavailable() {
        LocalDateTime visitTime = LocalDate.now().plusDays(1).atTime(8, 30);
        HttpHospitalAdapter faulty = adapter.withSimFault("timeout");

        HospitalAdapter.BookingResult res = faulty.book(DEPT, visitTime, "req-timeout");

        assertThat(res.ok()).isFalse();
        assertThat(res.message()).isEqualTo("院方接口暂时不可用，请稍后重试");
        assertThat(simulator.getBookAttemptCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("错误密钥或 bad_sign（401）：不重试，直接返回鉴权失败")
    void badSignDoesNotRetry() {
        LocalDateTime visitTime = LocalDate.now().plusDays(1).atTime(8, 30);

        HttpHospitalAdapter wrongSecretAdapter = new HttpHospitalAdapter(
                HospitalAdapterRegistry.DEMO_CODE,
                "演示院区",
                baseUrl,
                APP_KEY,
                "wrong-secret",
                Duration.ofSeconds(2),
                Duration.ofSeconds(3),
                2
        );

        HospitalAdapter.BookingResult wrongRes = wrongSecretAdapter.book(DEPT, visitTime, "req-wrong-secret");
        assertThat(wrongRes.ok()).isFalse();
        assertThat(wrongRes.message()).contains("认证失败");
        assertThat(simulator.getBookAttemptCount()).isEqualTo(1);

        simulator.resetState();
        HospitalAdapter.BookingResult faultRes = adapter.withSimFault("bad_sign")
                .book(DEPT, visitTime, "req-bad-sign");
        assertThat(faultRes.ok()).isFalse();
        assertThat(faultRes.message()).contains("认证失败");
        assertThat(simulator.getBookAttemptCount()).isEqualTo(1);
    }
}
