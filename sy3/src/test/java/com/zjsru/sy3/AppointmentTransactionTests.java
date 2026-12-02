package com.zjsru.sy3;

import com.zjsru.sy3.domain.AppointmentCreateRequest;
import com.zjsru.sy3.exception.BusinessException;
import com.zjsru.sy3.service.AppointmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 预约事务、防重校验、状态机取消与双线程并发抢最后一个号测试。
 */
@SpringBootTest
class AppointmentTransactionTests {

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final LocalDate testFutureDate = LocalDate.now().plusDays(40);
    private final LocalDate testToday = LocalDate.now();
    private Long scheduleIdOneSlot;
    private Long scheduleIdMultiSlot;

    @BeforeEach
    void setUp() {
        cleanTestRows();
        jdbcTemplate.update(
                "INSERT INTO sy3_schedule (doctor_id, visit_date, slot, total, remaining) VALUES (?, ?, 'AM', 1, 1)",
                1, testFutureDate);
        scheduleIdOneSlot = jdbcTemplate.queryForObject(
                "SELECT id FROM sy3_schedule WHERE doctor_id = 1 AND visit_date = ? AND slot = 'AM'",
                Long.class, testFutureDate);

        jdbcTemplate.update(
                "INSERT INTO sy3_schedule (doctor_id, visit_date, slot, total, remaining) VALUES (?, ?, 'PM', 5, 5)",
                1, testFutureDate);
        scheduleIdMultiSlot = jdbcTemplate.queryForObject(
                "SELECT id FROM sy3_schedule WHERE doctor_id = 1 AND visit_date = ? AND slot = 'PM'",
                Long.class, testFutureDate);
    }

    @AfterEach
    void tearDown() {
        cleanTestRows();
    }

    private void cleanTestRows() {
        jdbcTemplate.update("DELETE FROM sy3_appointment WHERE visit_date = ?", testFutureDate);
        jdbcTemplate.update("DELETE FROM sy3_schedule WHERE visit_date = ?", testFutureDate);
    }

    @Test
    void rejectsTodayOrPastDateAndInvalidSlot() {
        AppointmentCreateRequest todayReq = new AppointmentCreateRequest();
        todayReq.setDoctorId(1);
        todayReq.setVisitDate(testToday.toString());
        todayReq.setSlot("AM");
        assertThrows(BusinessException.class, () -> appointmentService.createAppointment("patient", todayReq));

        AppointmentCreateRequest badSlotReq = new AppointmentCreateRequest();
        badSlotReq.setDoctorId(1);
        badSlotReq.setVisitDate(testFutureDate.toString());
        badSlotReq.setSlot("NIGHT");
        assertThrows(BusinessException.class, () -> appointmentService.createAppointment("patient", badSlotReq));
    }

    @Test
    void createDuplicateCancelAndStateMachineWorkAtomically() {
        AppointmentCreateRequest req = new AppointmentCreateRequest();
        req.setDoctorId(1);
        req.setVisitDate(testFutureDate.toString());
        req.setSlot("PM");

        Map<String, Object> created = appointmentService.createAppointment("patient", req);
        assertNotNull(created.get("appointmentNo"));
        Long apptId = ((Number) created.get("appointmentId")).longValue();

        Integer remainingAfterBook = jdbcTemplate.queryForObject(
                "SELECT remaining FROM sy3_schedule WHERE id = ?", Integer.class, scheduleIdMultiSlot);
        assertEquals(4, remainingAfterBook);

        // 同患者同一时段重复提交必须被拒绝且不扣号源
        assertThrows(BusinessException.class, () -> appointmentService.createAppointment("patient", req));
        Integer remainingAfterDup = jdbcTemplate.queryForObject(
                "SELECT remaining FROM sy3_schedule WHERE id = ?", Integer.class, scheduleIdMultiSlot);
        assertEquals(4, remainingAfterDup);

        // 取消后状态变为 CANCELLED 且号源回补
        appointmentService.cancelAppointment("patient", apptId);
        Integer remainingAfterCancel = jdbcTemplate.queryForObject(
                "SELECT remaining FROM sy3_schedule WHERE id = ?", Integer.class, scheduleIdMultiSlot);
        assertEquals(5, remainingAfterCancel);

        // 不可重复取消
        assertThrows(BusinessException.class, () -> appointmentService.cancelAppointment("patient", apptId));

        // 取消后可重新预约同一时段，且已就诊记录不可取消
        Map<String, Object> rebooked = appointmentService.createAppointment("patient", req);
        Long rebookedId = ((Number) rebooked.get("appointmentId")).longValue();
        jdbcTemplate.update("UPDATE sy3_appointment SET status = 'COMPLETED' WHERE id = ?", rebookedId);
        assertThrows(BusinessException.class, () -> appointmentService.cancelAppointment("patient", rebookedId));
    }

    @Test
    void concurrentLastSlotAllowsOnlyOneSuccessWithoutOverselling() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        List<Future<Boolean>> futures = new ArrayList<>();
        for (String user : List.of("patient", "patient2")) {
            futures.add(pool.submit(() -> {
                AppointmentCreateRequest req = new AppointmentCreateRequest();
                req.setDoctorId(1);
                req.setVisitDate(testFutureDate.toString());
                req.setSlot("AM");
                ready.countDown();
                start.await();
                try {
                    appointmentService.createAppointment(user, req);
                    return true;
                } catch (BusinessException ex) {
                    return false;
                }
            }));
        }

        ready.await();
        start.countDown();

        int successCount = 0;
        for (Future<Boolean> f : futures) {
            if (f.get()) {
                successCount++;
            }
        }
        pool.shutdown();

        assertEquals(1, successCount);
        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT remaining FROM sy3_schedule WHERE id = ?", Integer.class, scheduleIdOneSlot);
        assertEquals(0, remaining);

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sy3_appointment WHERE schedule_id = ? AND status = 'PENDING'",
                Integer.class, scheduleIdOneSlot);
        assertTrue(rowCount != null && rowCount == 1);
    }
}
