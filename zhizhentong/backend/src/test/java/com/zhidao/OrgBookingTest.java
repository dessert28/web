package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 组织目录与预约挂号（选择医生）纵向切片集成测试。
 *
 * <p>覆盖：公开目录匿名可读、管理端权限边界、科室/医生/排班 CRUD、
 * 排班号源查询，以及指定医生预约成功扣减号源、原按科室预约链路保持兼容。
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrgBookingTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private String patientToken;
    private String adminToken;

    @BeforeEach
    void login() throws Exception {
        patientToken = loginAs("demo", "demo1234");
        adminToken = loginAs("admin", "demo1234");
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

    private JsonNode bodyOf(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("(a) 未登录可 GET /api/directory/doctors，返回种子医生")
    void anonymousCanListDirectoryDoctors() throws Exception {
        MvcResult r = mvc.perform(get("/api/directory/doctors"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = bodyOf(r);
        assertThat(body.path("code").asInt()).isZero();
        JsonNode data = body.path("data");
        assertThat(data.isArray()).isTrue();
        assertThat(data.size()).isGreaterThanOrEqualTo(10);
        boolean hasSeed = false;
        for (JsonNode d : data) {
            if (d.path("name").asText().contains("（演示）")) {
                hasSeed = true;
                break;
            }
        }
        assertThat(hasSeed).as("公开目录应包含种子医生").isTrue();
    }

    @Test
    @DisplayName("(b) 患者访问管理端科室 403，未登录 401")
    void adminDepartmentsRequiresAdmin() throws Exception {
        MvcResult patient = mvc.perform(get("/api/admin/departments")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andReturn();
        assertThat(bodyOf(patient).path("code").asInt()).isEqualTo(40300);

        mvc.perform(get("/api/admin/departments"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("(c) ADMIN 创建/更新/多条件分页查询/删除科室")
    void adminCrudDepartment() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String name = "测试科室-" + suffix;

        Map<String, Object> create = new LinkedHashMap<>();
        create.put("hospitalCode", "Z2-JFL");
        create.put("name", name);
        create.put("description", "集成测试科室");
        create.put("location", "测试楼 1F");
        create.put("sortOrder", 99);
        create.put("enabled", true);

        MvcResult created = mvc.perform(post("/api/admin/departments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(create)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode createdBody = bodyOf(created);
        assertThat(createdBody.path("code").asInt()).isZero();
        long id = createdBody.path("data").path("id").asLong();
        assertThat(id).isPositive();

        // 同院区同名再建应被拒绝为业务冲突
        mvc.perform(post("/api/admin/departments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(create)))
                .andExpect(status().isConflict());

        String updatedName = "测试科室改-" + suffix;
        create.put("name", updatedName);
        create.put("sortOrder", 88);
        create.put("enabled", false);
        mvc.perform(put("/api/admin/departments/" + id)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(create)))
                .andExpect(status().isOk());

        MvcResult page = mvc.perform(get("/api/admin/departments")
                        .param("hospitalCode", "Z2-JFL")
                        .param("keyword", updatedName)
                        .param("page", "1")
                        .param("size", "5")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode pageData = bodyOf(page).path("data");
        assertThat(pageData.path("total").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(pageData.path("records").isArray()).isTrue();
        JsonNode first = pageData.path("records").get(0);
        assertThat(first.path("id").asLong()).isEqualTo(id);
        assertThat(first.path("name").asText()).isEqualTo(updatedName);
        assertThat(first.path("sortOrder").asInt()).isEqualTo(88);
        assertThat(first.path("enabled").asBoolean()).isFalse();
        assertThat(first.path("hospitalName").asText()).isNotBlank();

        mvc.perform(delete("/api/admin/departments/" + id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        MvcResult afterDelete = mvc.perform(get("/api/admin/departments")
                        .param("hospitalCode", "Z2-JFL")
                        .param("keyword", updatedName)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(bodyOf(afterDelete).path("data").path("total").asLong()).isZero();
    }

    @Test
    @DisplayName("(d) ADMIN 创建医生与排班，公开号源接口可见")
    void adminCreateDoctorAndScheduleVisiblePublicly() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        long deptId = createDepartment("测试科室-" + suffix);

        Map<String, Object> doctor = new LinkedHashMap<>();
        doctor.put("hospitalCode", "Z2-JFL");
        doctor.put("departmentId", deptId);
        doctor.put("name", "测试医生-" + suffix);
        doctor.put("title", "主治医师");
        doctor.put("specialty", "测试方向");
        doctor.put("intro", "集成测试医生");
        doctor.put("enabled", true);

        MvcResult doctorRes = mvc.perform(post("/api/admin/doctors")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(doctor)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode doctorBody = bodyOf(doctorRes);
        assertThat(doctorBody.path("code").asInt()).isZero();
        long doctorId = doctorBody.path("data").path("id").asLong();

        LocalDate date = LocalDate.now().plusDays(2);
        Map<String, Object> schedule = new LinkedHashMap<>();
        schedule.put("doctorId", doctorId);
        schedule.put("workDate", date.toString());
        schedule.put("period", "AM");
        schedule.put("totalSlots", 5);
        schedule.put("remainingSlots", 5);
        schedule.put("enabled", true);

        mvc.perform(post("/api/admin/doctors/" + doctorId + "/schedules")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(schedule)))
                .andExpect(status().isOk());

        MvcResult slotsRes = mvc.perform(get("/api/directory/doctors/" + doctorId + "/slots")
                        .param("date", date.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode slotsBody = bodyOf(slotsRes);
        assertThat(slotsBody.path("code").asInt()).isZero();
        JsonNode slots = slotsBody.path("data");
        assertThat(slots.isArray()).isTrue();
        assertThat(slots.size()).isEqualTo(1);
        assertThat(slots.get(0).path("period").asText()).isEqualTo("AM");
        assertThat(slots.get(0).path("remainingSlots").asInt()).isEqualTo(5);
        assertThat(slots.get(0).path("visitTime").asText()).contains(date + "T08:30");

        MvcResult detailRes = mvc.perform(get("/api/directory/doctors/" + doctorId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode schedules = bodyOf(detailRes).path("data").path("schedules");
        assertThat(schedules.isArray()).isTrue();
        assertThat(schedules.size()).isEqualTo(1);

        // 自清理：删除医生会连带逻辑删除排班，再删除科室
        mvc.perform(delete("/api/admin/doctors/" + doctorId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/admin/departments/" + deptId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("(e) 患者带 doctorId 预约成功并扣减号源，不带 doctorId 的旧请求仍成功")
    void bookingWithDoctorDecrementsSchedule() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        long deptId = findDepartmentId("Z2-JFL", "心血管内科");
        assertThat(deptId).as("种子科室 心血管内科 应存在").isPositive();

        String doctorName = "测试预约医生-" + suffix;
        Map<String, Object> doctor = new LinkedHashMap<>();
        doctor.put("hospitalCode", "Z2-JFL");
        doctor.put("departmentId", deptId);
        doctor.put("name", doctorName);
        doctor.put("title", "主治医师");
        doctor.put("enabled", true);
        MvcResult doctorRes = mvc.perform(post("/api/admin/doctors")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(doctor)))
                .andExpect(status().isOk())
                .andReturn();
        long doctorId = bodyOf(doctorRes).path("data").path("id").asLong();

        LocalDate date = LocalDate.now().plusDays(2);
        Map<String, Object> schedule = new LinkedHashMap<>();
        schedule.put("doctorId", doctorId);
        schedule.put("workDate", date.toString());
        schedule.put("period", "AM");
        schedule.put("totalSlots", 2);
        schedule.put("remainingSlots", 2);
        schedule.put("enabled", true);
        MvcResult scheduleRes = mvc.perform(post("/api/admin/doctors/" + doctorId + "/schedules")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(schedule)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(bodyOf(scheduleRes).path("code").asInt()).isZero();

        Map<String, Object> booking = new LinkedHashMap<>();
        booking.put("hospitalCode", "Z2-JFL");
        booking.put("department", "心血管内科");
        booking.put("visitTime", date + "T08:30:00");
        booking.put("remark", "指定医生预约");
        booking.put("doctorId", doctorId);

        MvcResult bookingRes = mvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(booking)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode bookingBody = bodyOf(bookingRes);
        assertThat(bookingBody.path("code").asInt()).isZero();
        JsonNode order = bookingBody.path("data");
        long orderId = order.path("id").asLong();
        assertThat(order.path("doctorId").asLong()).isEqualTo(doctorId);
        assertThat(order.path("doctorName").asText()).isEqualTo(doctorName);

        MvcResult getRes = mvc.perform(get("/api/bookings/" + orderId)
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(bodyOf(getRes).path("data").path("doctorName").asText()).isEqualTo(doctorName);

        MvcResult schedulesRes = mvc.perform(get("/api/admin/doctors/" + doctorId + "/schedules")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode scheduleRows = bodyOf(schedulesRes).path("data");
        assertThat(scheduleRows.size()).isEqualTo(1);
        assertThat(scheduleRows.get(0).path("remainingSlots").asInt()).isEqualTo(1);

        // 旧链路：不传 doctorId，仍按科室挂号成功
        LocalDate oldDate = LocalDate.now().plusDays(3);
        Map<String, Object> oldBooking = new LinkedHashMap<>();
        oldBooking.put("hospitalCode", "Z2-JFL");
        oldBooking.put("department", "心血管内科");
        oldBooking.put("visitTime", oldDate + "T08:30:00");
        MvcResult oldRes = mvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(oldBooking)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode oldBody = bodyOf(oldRes);
        assertThat(oldBody.path("code").asInt()).isZero();
        // 不传 doctorId 时自动归属该院区该科室启用医生（id 最小）
        assertThat(oldBody.path("data").path("doctorId").asLong()).isPositive();
        assertThat(oldBody.path("data").path("doctorName").asText()).isNotBlank();

        mvc.perform(delete("/api/admin/doctors/" + doctorId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    private long createDepartment(String name) throws Exception {
        Map<String, Object> dept = new LinkedHashMap<>();
        dept.put("hospitalCode", "Z2-JFL");
        dept.put("name", name);
        dept.put("sortOrder", 10);
        dept.put("enabled", true);
        MvcResult res = mvc.perform(post("/api/admin/departments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(dept)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = bodyOf(res);
        assertThat(body.path("code").asInt()).isZero();
        return body.path("data").path("id").asLong();
    }

    private long findDepartmentId(String hospitalCode, String name) throws Exception {
        MvcResult res = mvc.perform(get("/api/directory/departments")
                        .param("hospitalCode", hospitalCode)
                        .param("keyword", name))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = bodyOf(res).path("data");
        for (JsonNode d : data) {
            if (name.equals(d.path("name").asText())) {
                return d.path("id").asLong();
            }
        }
        return -1;
    }
}
