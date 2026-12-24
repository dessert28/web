package com.zhidao;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.ReminderTask;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.ReminderTaskMapper;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 家庭成员档案与 X-Member-Id 成员上下文隔离。
 */
@SpringBootTest
@AutoConfigureMockMvc
class FamilyMemberIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private BookingOrderMapper bookingMapper;

    @Autowired
    private ReminderTaskMapper reminderMapper;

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
                                "username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data").path("token").asText();
    }

    private long createMember(String token, String name) throws Exception {
        String body = mvc.perform(post("/api/patient/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "name", name,
                                "relation", "父亲",
                                "birthYear", 1958,
                                "gender", "MALE",
                                "allergies", "青霉素，磺胺",
                                "chronics", "高血压",
                                "medications", "氨氯地平"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data").path("id").asLong();
    }

    private void deleteMember(String token, long id) throws Exception {
        mvc.perform(delete("/api/patient/members/" + id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("成员列表含本人 id=0，创建后可读回档案并按成员隔离")
    void listCreateProfileIsolation() throws Exception {
        long memberId = createMember(patientToken, "单测父亲-" + System.nanoTime());
        try {
            String listBody = mvc.perform(get("/api/patient/members")
                            .header("Authorization", "Bearer " + patientToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            JsonNode list = json.readTree(listBody).path("data");
            assertThat(list.get(0).path("id").asLong()).isZero();
            assertThat(list.get(0).path("self").asBoolean()).isTrue();

            String memberProfile = mvc.perform(get("/api/patient/profile")
                            .header("Authorization", "Bearer " + patientToken)
                            .header("X-Member-Id", String.valueOf(memberId)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            JsonNode p = json.readTree(memberProfile).path("data");
            assertThat(p.path("birthYear").asInt()).isEqualTo(1958);
            assertThat(p.path("allergies").toString()).contains("青霉素").contains("磺胺");
            assertThat(p.path("allergies").size()).isEqualTo(2);

            // 当前选中成员时不允许直接改本人档案接口
            mvc.perform(put("/api/patient/profile")
                            .header("Authorization", "Bearer " + patientToken)
                            .header("X-Member-Id", String.valueOf(memberId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"birthYear\":1990}"))
                    .andExpect(status().isBadRequest());
        } finally {
            deleteMember(patientToken, memberId);
        }
    }

    @Test
    @DisplayName("非法 X-Member-Id 返回 40001，他人成员返回 40401")
    void invalidOrForeignMemberRejected() throws Exception {
        String bad = mvc.perform(get("/api/patient/profile")
                        .header("Authorization", "Bearer " + patientToken)
                        .header("X-Member-Id", "abc"))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(bad).path("code").asInt()).isEqualTo(40001);

        long memberId = createMember(patientToken, "单测越权-" + System.nanoTime());
        try {
            String foreign = mvc.perform(get("/api/patient/profile")
                            .header("Authorization", "Bearer " + adminToken)
                            .header("X-Member-Id", String.valueOf(memberId)))
                    .andExpect(status().isNotFound())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(json.readTree(foreign).path("code").asInt()).isEqualTo(40401);
        } finally {
            deleteMember(patientToken, memberId);
        }
    }

    @Test
    @DisplayName("同一账号最多 10 位家庭成员，第 11 位拒绝")
    void maxTenMembers() throws Exception {
        String phone = "139" + String.format("%08d", Math.abs(System.nanoTime() % 100_000_000L));
        String body = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "name", "上限测试",
                                "phone", phone,
                                "password", "demo1234",
                                "agreed", true))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String token = json.readTree(body).path("data").path("token").asText();
        assertThat(token).isNotBlank();

        List<Long> created = new ArrayList<>();
        try {
            for (int i = 0; i < 10; i++) {
                created.add(createMember(token, "成员" + i));
            }
            mvc.perform(post("/api/patient/members")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("name", "第11位"))))
                    .andExpect(status().isBadRequest());
        } finally {
            for (Long id : created) {
                deleteMember(token, id);
            }
        }
    }

    @Test
    @DisplayName("病历、预约、提醒随当前成员隔离，跨成员按不存在处理")
    void recordsBookingsRemindersIsolated() throws Exception {
        long memberId = createMember(patientToken, "单测隔离-" + System.nanoTime());
        List<Long> cleanupBookings = new ArrayList<>();
        List<Long> cleanupReminders = new ArrayList<>();
        try {
            String hdr = String.valueOf(memberId);

            // 病历：带成员头写入，只在成员上下文可见
            String added = mvc.perform(post("/api/patient/records")
                            .header("Authorization", "Bearer " + patientToken)
                            .header("X-Member-Id", hdr)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "hospitalCode", "Z2-JFL",
                                    "visitDate", LocalDate.now().toString(),
                                    "department", "心血管内科",
                                    "diagnosisBrief", "成员病历"))))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            long recordId = json.readTree(added).path("data").path("id").asLong();

            String memberRecords = mvc.perform(get("/api/patient/records")
                            .header("Authorization", "Bearer " + patientToken)
                            .header("X-Member-Id", hdr))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(json.readTree(memberRecords).path("data").path("records").toString())
                    .contains(String.valueOf(recordId));

            String selfRecords = mvc.perform(get("/api/patient/records")
                            .header("Authorization", "Bearer " + patientToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(json.readTree(selfRecords).path("data").path("records").toString())
                    .doesNotContain("\"id\":" + recordId + ",");

            // 预约：成员单只在成员上下文可见，get 按当前成员校验
            BookingOrder b = new BookingOrder();
            b.setUserId(1L);
            b.setMemberId(memberId);
            b.setHospitalCode("Z2-JFL");
            b.setDepartment("心血管内科");
            b.setVisitTime(LocalDateTime.now().plusDays(2));
            b.setStatus(BookingOrder.STATUS_CREATED);
            b.setVersion(0);
            bookingMapper.insert(b);
            cleanupBookings.add(b.getId());

            String withMember = mvc.perform(get("/api/bookings")
                            .header("Authorization", "Bearer " + patientToken)
                            .header("X-Member-Id", hdr))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(withMember).contains("\"id\":" + b.getId());

            String selfBookings = mvc.perform(get("/api/bookings")
                            .header("Authorization", "Bearer " + patientToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(selfBookings).doesNotContain("\"id\":" + b.getId() + ",");

            mvc.perform(get("/api/bookings/" + b.getId())
                            .header("Authorization", "Bearer " + patientToken))
                    .andExpect(status().isNotFound());

            // 提醒：成员提醒只在成员上下文可见，跨成员标记完成按不存在
            ReminderTask t = new ReminderTask();
            t.setUserId(1L);
            t.setMemberId(memberId);
            t.setRefType(ReminderTask.REF_BOOKING);
            t.setRefId(b.getId());
            t.setTitle("成员提醒");
            t.setReason("单测");
            t.setDueAt(LocalDateTime.now().plusHours(1));
            t.setStatus(ReminderTask.STATUS_PENDING);
            t.setDedupeKey("TEST|MEMBER|" + System.nanoTime());
            reminderMapper.insert(t);
            cleanupReminders.add(t.getId());

            String remindersWith = mvc.perform(get("/api/reminders/all")
                            .header("Authorization", "Bearer " + patientToken)
                            .header("X-Member-Id", hdr))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(remindersWith).contains(t.getTitle());

            String remindersSelf = mvc.perform(get("/api/reminders/all")
                            .header("Authorization", "Bearer " + patientToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(remindersSelf).doesNotContain(t.getTitle());

            mvc.perform(post("/api/reminders/" + t.getId() + "/done")
                            .header("Authorization", "Bearer " + patientToken))
                    .andExpect(status().isNotFound());
        } finally {
            for (Long id : cleanupReminders) reminderMapper.deleteById(id);
            for (Long id : cleanupBookings) bookingMapper.deleteById(id);
            deleteMember(patientToken, memberId);
        }
    }
}
