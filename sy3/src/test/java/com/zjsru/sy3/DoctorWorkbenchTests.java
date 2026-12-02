package com.zjsru.sy3;

import com.zjsru.sy3.domain.AppointmentCreateRequest;
import com.zjsru.sy3.service.AppointmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 医生端工作台数据隔离与异常日期容错测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
class DoctorWorkbenchTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final LocalDate testDate = LocalDate.now().plusDays(41);
    private String apptNoDoc1;
    private String apptNoDoc2;

    @BeforeEach
    void setUp() {
        clean();
        jdbcTemplate.update("INSERT INTO sy3_schedule (doctor_id, visit_date, slot, total, remaining) VALUES (1, ?, 'AM', 5, 5)", testDate);
        jdbcTemplate.update("INSERT INTO sy3_schedule (doctor_id, visit_date, slot, total, remaining) VALUES (2, ?, 'AM', 5, 5)", testDate);

        AppointmentCreateRequest r1 = new AppointmentCreateRequest();
        r1.setDoctorId(1);
        r1.setVisitDate(testDate.toString());
        r1.setSlot("AM");
        Map<String, Object> res1 = appointmentService.createAppointment("patient", r1);
        apptNoDoc1 = (String) res1.get("appointmentNo");

        AppointmentCreateRequest r2 = new AppointmentCreateRequest();
        r2.setDoctorId(2);
        r2.setVisitDate(testDate.toString());
        r2.setSlot("AM");
        Map<String, Object> res2 = appointmentService.createAppointment("patient2", r2);
        apptNoDoc2 = (String) res2.get("appointmentNo");
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    private void clean() {
        jdbcTemplate.update("DELETE FROM sy3_appointment WHERE visit_date = ?", testDate);
        jdbcTemplate.update("DELETE FROM sy3_schedule WHERE visit_date = ?", testDate);
    }

    @Test
    @WithMockUser(username = "doctor", roles = "DOCTOR")
    void doctorOneSeesOnlyOwnAppointmentsAndIgnoresTamperedParam() throws Exception {
        mockMvc.perform(get("/doctor/workbench")
                        .param("date", testDate.toString())
                        .param("doctorId", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(apptNoDoc1)))
                .andExpect(content().string(not(containsString(apptNoDoc2))));
    }

    @Test
    @WithMockUser(username = "doctor2", roles = "DOCTOR")
    void doctorTwoSeesOnlyOwnAppointments() throws Exception {
        mockMvc.perform(get("/api/doctor/appointments")
                        .param("date", testDate.toString())
                        .param("doctorId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.appointments[0].appointmentNo").value(apptNoDoc2));
    }

    @Test
    @WithMockUser(username = "doctor", roles = "DOCTOR")
    void invalidDateDoesNotReturn500() throws Exception {
        mockMvc.perform(get("/doctor/workbench").param("date", "not-a-date"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("日期格式无效")));
    }
}
