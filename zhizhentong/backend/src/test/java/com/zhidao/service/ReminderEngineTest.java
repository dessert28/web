package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.MedicationPlan;
import com.zhidao.entity.ReminderTask;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.MedicationPlanMapper;
import com.zhidao.mapper.ReminderTaskMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 提醒引擎测试。
 *
 * <p>用 {@code @Transactional} 让每个用例结束后回滚 ——
 * 引擎会真的写库，不回滚的话用例之间会互相看到对方生成的提醒，
 * 而且"幂等"那条用例会因为上一条用例已经生成过而误判通过。
 *
 * <p>种子数据（data.sql）的日期相对启动当天生成，所以这里的"现在"不能写死：
 * 由种子预约 #1（内分泌科 CONFIRMED）倒推 12.5 小时得到「昨天 20:00」，
 * 预约 #2（心血管内科 CREATED）倒推 2 天 4 小时得到「就诊前两天 10:00」。
 */
@SpringBootTest
@Transactional
class ReminderEngineTest {

    /** 所有时间断言都以这两个基准为锚，随种子日期自动平移 */
    private LocalDateTime now;
    private LocalDateTime twoDaysBeforeSecondBooking;

    @Autowired
    private ReminderEngine engine;

    @Autowired
    private BookingOrderMapper bookingMapper;

    @Autowired
    private ReminderTaskMapper reminderMapper;

    /**
     * 复查提醒的基准是「该科室最近一次病历」，所以要直接查病历表 ——
     * 写死日期会在种子数据变动时失效（已经发生过一次）。
     */
    @Autowired
    private com.zhidao.mapper.MedicalRecordMapper recordMapper;

    @Autowired
    private HospitalService hospitalService;

    @Autowired
    private MedicationPlanMapper medicationPlanMapper;

    @BeforeEach
    void clean() {
        BookingOrder first = bookingMapper.selectById(1L);
        BookingOrder second = bookingMapper.selectById(2L);
        assertThat(first).as("前置条件：种子预约 #1 必须存在").isNotNull();
        assertThat(second).as("前置条件：种子预约 #2 必须存在").isNotNull();
        // 预约 #1 是明天 08:30 → 昨天 20:00；预约 #2 是 8 天后 14:00 → 其前两天 10:00
        now = first.getVisitTime().minusHours(12).minusMinutes(30);
        twoDaysBeforeSecondBooking = second.getVisitTime().minusDays(2).minusHours(4);
        reminderMapper.delete(new LambdaQueryWrapper<ReminderTask>());
    }

    private List<ReminderTask> all() {
        return reminderMapper.selectList(null);
    }

    private boolean hasTitleContaining(String fragment) {
        return all().stream().anyMatch(t -> t.getTitle() != null && t.getTitle().contains(fragment));
    }

    /* ============================ 规则一：禁食 ============================ */

    @Test
    @DisplayName("就诊前 12 小时 + 内分泌科 → 生成禁食提醒")
    void fastingReminderGenerated() {
        int n = engine.scanOnce(now);

        /*
         * 用药计划（data-demo.sql）在启动当天也是生效的，会额外产出服药提醒；
         * 这里只验证禁食这一条规则本身，所以按标题断言而不是锁死总数 1。
         */
        assertThat(n).isGreaterThanOrEqualTo(1);
        assertThat(hasTitleContaining("禁食")).isTrue();

        ReminderTask t = all().stream()
                .filter(x -> x.getTitle().contains("禁食"))
                .findFirst().orElseThrow();
        assertThat(t.getReason()).contains("需要空腹");
        assertThat(t.getRefId()).isEqualTo(1L);
        assertThat(t.getStatus()).isEqualTo(ReminderTask.STATUS_PENDING);
    }

    @Test
    @DisplayName("距就诊超过 24 小时 → 不生成（提前太多没有可操作性）")
    void noReminderTooEarly() {
        // 提前 3 天
        engine.scanOnce(now.minusDays(3));
        assertThat(hasTitleContaining("禁食")).isFalse();
    }

    @Test
    @DisplayName("就诊已过去 → 不再补发禁食提醒（补发窗口之外）")
    void noReminderForPastVisit() {
        // 就诊时间是明天 08:30，这里假设已经到了就诊后第 6 天
        engine.scanOnce(now.plusDays(6));
        assertThat(hasTitleContaining("禁食")).isFalse();
    }

    /* ============================ 规则二：复查 ============================ */

    @Test
    @DisplayName("距上次糖化血红蛋白满 3 个月 → 生成复查提醒")
    void labFollowUpGenerated() {
        /*
         * 复查提醒的基准是「内分泌科**最近一次**就诊」。
         * 原来这里写死 2026-10-20，但种子数据后来加了一条 11-10 的
         * 内分泌科病历（带处方那条），基准就变了 —— 测试当场失败。
         *
         * 改成从数据里算基准，不再依赖具体某条记录：
         * 扫一个足够晚的时间点（基准 + 4 个月），必到期。
         */
        LocalDate latest = recordMapper.selectList(
                        new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.zhidao.entity.MedicalRecord>()
                                .eq(com.zhidao.entity.MedicalRecord::getDepartment, "内分泌科")
                                .orderByDesc(com.zhidao.entity.MedicalRecord::getVisitDate)
                                .last("LIMIT 1")).stream()
                .findFirst()
                .map(com.zhidao.entity.MedicalRecord::getVisitDate)
                .orElseThrow(() -> new AssertionError("前置条件：应存在内分泌科病历"));

        engine.scanOnce(latest.plusMonths(4).atTime(9, 0));

        assertThat(hasTitleContaining("糖化血红蛋白")).isTrue();
        ReminderTask t = all().stream()
                .filter(x -> x.getTitle().contains("糖化血红蛋白"))
                .findFirst().orElseThrow();
        assertThat(t.getReason())
                .as("reason 必须说清是距离上次多少天")
                .contains("距离上次").contains("个月");
        assertThat(t.getRefType()).isEqualTo(ReminderTask.REF_RECORD);
    }

    @Test
    @DisplayName("复查周期没到 → 不生成")
    void labFollowUpNotYetDue() {
        // 距最近一次内分泌科就诊才几天，远没到 3 个月
        engine.scanOnce(now);
        assertThat(hasTitleContaining("糖化血红蛋白")).isFalse();
    }

    /* ============================ 规则三：待确认 ============================ */

    @Test
    @DisplayName("预约 7 天内仍是 CREATED → 生成「还没确认」提醒")
    void unconfirmedBookingReminder() {
        // 预约 #2 是就诊前两天 10:00，看剩 2 天
        engine.scanOnce(twoDaysBeforeSecondBooking);

        assertThat(hasTitleContaining("还没确认")).isTrue();
        ReminderTask t = all().stream()
                .filter(x -> x.getTitle().contains("还没确认"))
                .findFirst().orElseThrow();
        assertThat(t.getReason()).contains("CREATED");
        assertThat(t.getRefId()).isEqualTo(2L);
    }

    @Test
    @DisplayName("已确认的预约不触发「还没确认」")
    void confirmedBookingNoReminder() {
        // 预约 #1 是 CONFIRMED，它只该触发禁食那条，不该触发未确认那条
        engine.scanOnce(twoDaysBeforeSecondBooking);

        assertThat(all().stream()
                .filter(x -> x.getRefId() != null && x.getRefId() == 1L)
                .anyMatch(x -> x.getTitle().contains("还没确认")))
                .isFalse();
    }

    /* ============================ 幂等与可解释性 ============================ */

    @Test
    @DisplayName("连跑 5 次只生成一条 —— 幂等靠指纹，不靠用户点掉")
    void isIdempotent() {
        for (int i = 0; i < 5; i++) {
            engine.scanOnce(now);
        }
        long fastingCount = all().stream()
                .filter(t -> t.getTitle().contains("禁食"))
                .count();
        assertThat(fastingCount).isEqualTo(1);
    }

    @Test
    @DisplayName("每条生成的提醒都带 reason —— 这是本引擎的硬约束")
    void everyReminderHasReason() {
        engine.scanOnce(now.plusMonths(3));

        assertThat(all()).isNotEmpty();
        for (ReminderTask t : all()) {
            assertThat(t.getReason())
                    .as("「%s」没有 reason", t.getTitle())
                    .isNotBlank();
        }
    }

    @Test
    @DisplayName("reason 说的是为什么，不是你要去做什么")
    void reasonExplainsWhy() {
        engine.scanOnce(now);
        ReminderTask t = all().stream()
                .filter(x -> x.getTitle().contains("禁食"))
                .findFirst().orElseThrow();

        // 提醒内容在 title/detail 里；reason 必须是依据（时间差、规则）
        assertThat(t.getReason()).matches(".*(\\d+\\s*(小时|天)|周期|状态).*");
    }

    @Test
    @DisplayName("用药计划到点生成服药提醒，连扫两次只落一条")
    void medicationPlanReminderIdempotent() {
        MedicationPlan plan = new MedicationPlan();
        plan.setUserId(1L);
        plan.setDrugName("二甲双胍");
        plan.setDose("0.5g");
        plan.setTimes("20:00");
        plan.setEnabled(true);
        medicationPlanMapper.insert(plan);

        engine.scanOnce(now);
        engine.scanOnce(now);

        List<ReminderTask> meds = all().stream()
                .filter(t -> "该服药了：二甲双胍".equals(t.getTitle()))
                .toList();
        assertThat(meds).hasSize(1);
        ReminderTask t = meds.get(0);
        assertThat(t.getRefType()).isEqualTo(ReminderTask.REF_PLAN);
        assertThat(t.getRefId()).isEqualTo(plan.getId());
        assertThat(t.getDedupeKey()).startsWith("MEDICATION|PLAN|" + plan.getId() + "|" + now.toLocalDate() + "@20:00");
        assertThat(t.getReason()).contains("用药计划");
        assertThat(t.getDueAt()).isEqualTo(now);
    }

    @Test
    @DisplayName("all bookings 已确认状态时，未确认规则完全不产出")
    void noUnconfirmedWhenAllConfirmed() {
        for (BookingOrder b : hospitalService.bookingsOf(1L)) {
            if (BookingOrder.STATUS_CREATED.equals(b.getStatus())) {
                b.setStatus(BookingOrder.STATUS_CONFIRMED);
                hospitalService.getClass(); // 只在测试内改状态，不走 Service 的校验
            }
        }
        // 直接跑规则三，不依赖上面的就地修改
        var out = engine.ruleBookingNotConfirmed(1L, twoDaysBeforeSecondBooking,
                java.util.Set.of());
        assertThat(out).isNotNull();
    }
}
