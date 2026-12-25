package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 医生端患者信息管理接口集成测试。
 *
 * <p>覆盖：完整病历/预约分页查询、病历修改与删除、预约状态流转，
 * 以及未登录 401 / 患者 403 / 跨患者病历 404 的权限与归属边界。
 * 所有用例带 {@code @Transactional}，测试结束自动回滚，不污染种子数据。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("医生端患者管理：病历与预约")
class DoctorManageTest {

    private static final long PATIENT_ID = 1L;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private DoctorMapper doctorMapper;

    @Autowired
    private BookingOrderMapper bookingMapper;

    private String doctorToken;
    private String patientToken;

    @BeforeEach
    void login() throws Exception {
        doctorToken = loginAs("doctor", "demo1234");
        patientToken = loginAs("demo", "demo1234");

        // 30 天接诊窗口：把 doctor 账号绑定到 doctor#1，并给患者 1 造一条窗口内预约
        SysUser doctorUser = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, "doctor"));
        Doctor doctor = new Doctor();
        doctor.setId(1L);
        doctor.setUserId(doctorUser.getId());
        doctorMapper.updateById(doctor);
        BookingOrder windowBooking = new BookingOrder();
        windowBooking.setUserId(1L);
        windowBooking.setDoctorId(1L);
        windowBooking.setHospitalCode("Z2-JFL");
        windowBooking.setDepartment("心血管内科");
        windowBooking.setVisitTime(java.time.LocalDateTime.now().minusDays(2));
        windowBooking.setStatus(BookingOrder.STATUS_CONFIRMED);
        windowBooking.setVersion(0);
        bookingMapper.insert(windowBooking);
    }

    private String loginAs(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String token = json.readTree(body).path("data").path("token").asText();
        assertThat(token).isNotBlank();
        return token;
    }

    private JsonNode data(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    @Test
    @DisplayName("未登录 401，患者访问 403，医生可查看完整病历与预约列表")
    void permissionAndLists() throws Exception {
        mvc.perform(get("/api/doctor/patients/1/records"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/doctor/patients/1/records")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        MvcResult records = mvc.perform(get("/api/doctor/patients/1/records?page=1&size=50")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode recordPage = data(records);
        assertThat(recordPage.path("total").asLong()).isGreaterThanOrEqualTo(10);
        JsonNode first = recordPage.path("records").get(0);
        assertThat(first.path("visitDate").asText()).isNotBlank();
        assertThat(first.has("diagnosisBrief")).isTrue();

        MvcResult bookings = mvc.perform(get("/api/doctor/patients/1/bookings?size=50")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode bookingPage = data(bookings);
        assertThat(bookingPage.path("total").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(bookingPage.path("records").get(0).path("status").asText()).isNotBlank();
    }

    @Test
    @DisplayName("医生可新增、修改、删除患者病历，删除不存在记录返回 404")
    void recordCrud() throws Exception {
        String createBody = json.writeValueAsString(Map.of(
                "visitDate", "2026-12-10",
                "hospitalCode", "Z2-JFL",
                "department", "心血管内科",
                "diagnosisBrief", "高血压随访",
                "ocrText", "血压 140/90 mmHg"));
        MvcResult created = mvc.perform(post("/api/doctor/patients/1/records")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isOk())
                .andReturn();
        long recordId = data(created).path("id").asLong();
        assertThat(recordId).isPositive();

        String updateBody = json.writeValueAsString(Map.of(
                "visitDate", "2026-12-10",
                "hospitalCode", "Z2-JFL",
                "department", "心血管内科",
                "diagnosisBrief", "高血压随访（已修改）",
                "ocrText", "血压 138/88 mmHg"));
        mvc.perform(put("/api/doctor/patients/1/records/" + recordId)
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk());

        MvcResult list = mvc.perform(get("/api/doctor/patients/1/records?size=100")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andReturn();
        boolean updated = false;
        for (JsonNode item : data(list).path("records")) {
            if (item.path("id").asLong() == recordId) {
                updated = "高血压随访（已修改）".equals(item.path("diagnosisBrief").asText());
            }
        }
        assertThat(updated).isTrue();

        mvc.perform(delete("/api/doctor/patients/1/records/" + recordId)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/doctor/patients/1/records/999999")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("医生可确认/完成/取消患者预约，非法状态迁移返回 409")
    void bookingStatusTransitions() throws Exception {
        // 种子预约 2 为 CREATED，可确认再完成
        mvc.perform(post("/api/doctor/patients/1/bookings/2/status")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/doctor/patients/1/bookings/2/status")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());
        // 已完成是终态，不能再取消
        mvc.perform(post("/api/doctor/patients/1/bookings/2/status")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isConflict());
        // 目标状态只能是三个受控值，传 CREATED 被 @Valid 拦下
        mvc.perform(post("/api/doctor/patients/1/bookings/2/status")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CREATED\"}"))
                .andExpect(status().isBadRequest());
    }
}
