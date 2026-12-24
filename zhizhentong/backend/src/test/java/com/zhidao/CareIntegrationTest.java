package com.zhidao;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.SelfMetric;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.SelfMetricMapper;
import com.zhidao.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 医患随访、消息与随访摘要：30 天窗口、反馈归属、消息回复、规则摘要与无 Key 降级。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CareIntegrationTest {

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

    @Autowired
    private SelfMetricMapper selfMetricMapper;

    private String patientToken;
    private String doctorToken;
    private String adminToken;
    private long doctorUserId;
    private long doctorRowId;
    private long patientUserId;
    private long adminUserId;

    @BeforeEach
    void setup() throws Exception {
        patientToken = loginAs("demo", "demo1234");
        doctorToken = loginAs("doctor", "demo1234");
        adminToken = loginAs("admin", "demo1234");

        patientUserId = user("demo").getId();
        doctorUserId = user("doctor").getId();
        adminUserId = user("admin").getId();

        // 让医生账号绑定 doctor 表记录，并建立一条 30 天窗口内的预约
        Doctor doctor = new Doctor();
        doctor.setId(1L);
        doctor.setUserId(doctorUserId);
        doctorMapper.updateById(doctor);
        doctorRowId = 1L;
        insertBooking(patientUserId, doctorRowId, LocalDateTime.now().minusDays(3), BookingOrder.STATUS_CONFIRMED);
    }

    private SysUser user(String username) {
        return userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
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

    private void insertBooking(long userId, long doctorId, LocalDateTime visitTime, String status) {
        BookingOrder b = new BookingOrder();
        b.setUserId(userId);
        b.setDoctorId(doctorId);
        b.setHospitalCode("Z2-JFL");
        b.setDepartment("心血管内科");
        b.setVisitTime(visitTime);
        b.setStatus(status);
        b.setVersion(0);
        bookingMapper.insert(b);
    }

    private JsonNode postJson(String path, String token, Object body, int expectStatus) throws Exception {
        String out = mvc.perform(post(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().is(expectStatus))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(out);
    }

    private JsonNode getJson(String path, String token, int expectStatus) throws Exception {
        String out = mvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().is(expectStatus))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(out);
    }

    @Test
    @DisplayName("30 天窗口内医生可建随访/发消息；窗口外患者返回 403")
    void doctorWindowAllowAndDeny() throws Exception {
        JsonNode created = postJson("/api/doctor/care/" + patientUserId + "/followups", doctorToken,
                Map.of("title", "一周后复测血压", "content", "每天早晚测一次", "dueDate", LocalDate.now().plusDays(7).toString()),
                200);
        long planId = created.path("data").path("id").asLong();
        assertThat(planId).isPositive();
        assertThat(created.path("data").path("status").asText()).isEqualTo("ACTIVE");

        JsonNode list = getJson("/api/doctor/care/" + patientUserId + "/followups", doctorToken, 200);
        assertThat(list.path("data").toString()).contains("一周后复测血压");

        // 窗口外：另一名患者只有 40 天前的预约
        long otherPatient = registerPatient("13900000001");
        insertBooking(otherPatient, doctorRowId, LocalDateTime.now().minusDays(40), BookingOrder.STATUS_CONFIRMED);
        JsonNode denied = postJson("/api/doctor/care/" + otherPatient + "/followups", doctorToken,
                Map.of("title", "不应创建"), 403);
        assertThat(denied.path("code").asInt()).isEqualTo(40301);
        assertThat(denied.path("message").asText()).contains("30 天");

        // 患者不能调用医生随访接口
        postJson("/api/doctor/care/" + patientUserId + "/followups", patientToken,
                Map.of("title", "越权"), 403);

        // 管理员放行
        postJson("/api/doctor/care/" + otherPatient + "/followups", adminToken,
                Map.of("title", "管理员随访"), 200);
    }

    private long registerPatient(String phone) throws Exception {
        String body = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "name", "随访测试", "phone", phone, "password", "demo1234", "agreed", true))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long id = json.readTree(body).path("data").path("userId").asLong();
        return id;
    }

    @Test
    @DisplayName("患者反馈归属本人、快照当前成员最近自测指标；转诊他人名下计划返回 404")
    void patientFeedbackOwnershipAndSnapshot() throws Exception {
        long planId = postJson("/api/doctor/care/" + patientUserId + "/followups", doctorToken,
                Map.of("title", "血压随访"), 200).path("data").path("id").asLong();

        SelfMetric m = new SelfMetric();
        m.setUserId(patientUserId);
        m.setMetricType("BP");
        m.setValue1(158.0);
        m.setValue2(96.0);
        m.setUnit("mmHg");
        m.setMeasuredAt(LocalDate.now());
        selfMetricMapper.insert(m);

        JsonNode fb = postJson("/api/patient/care/followups/" + planId + "/feedback", patientToken,
                Map.of("symptomChange", "WORSE", "symptomNote", "头晕加重",
                        "medicationAdherence", "OCCASIONAL_MISSED", "medicationNote", "有时忘记",
                        "rechecked", false, "note", "最近睡眠差"), 200);
        JsonNode data = fb.path("data");
        assertThat(data.path("symptomChange").asText()).isEqualTo("WORSE");
        assertThat(data.path("metricSnapshot").asText()).contains("血压 158.0/96.0").contains("mmHg");

        // 非法枚举
        JsonNode badEnum = postJson("/api/patient/care/followups/" + planId + "/feedback", patientToken,
                Map.of("symptomChange", "MUCH_BETTER"), 400);
        assertThat(badEnum.path("code").asInt()).isEqualTo(40001);

        // 另一名患者无法给别人的随访计划反馈
        long otherPatientId = registerPatient("13900000002");
        String otherPhone = "13900000002";
        String otherToken = loginAs(otherPhone, "demo1234");
        postJson("/api/patient/care/followups/" + planId + "/feedback", otherToken,
                Map.of("symptomChange", "SAME"), 404);

        // 患者可标记完成
        JsonNode done = postJson("/api/patient/care/followups/" + planId + "/done", patientToken, Map.of(), 200);
        assertThat(done.path("data").path("status").asText()).isEqualTo("DONE");
        postJson("/api/patient/care/followups/" + planId + "/done", patientToken, Map.of(), 409);

        assertThat(otherPatientId).isPositive();
    }

    @Test
    @DisplayName("医患消息：医生发送后患者可见，仅接诊关系医生可回复")
    void messagesAndReply() throws Exception {
        postJson("/api/doctor/care/" + patientUserId + "/messages", doctorToken,
                Map.of("content", "请按时复测血压"), 200);

        JsonNode patientMessages = getJson("/api/patient/care/messages", patientToken, 200);
        assertThat(patientMessages.path("data").toString()).contains("请按时复测血压");

        JsonNode reply = postJson("/api/patient/care/messages", patientToken,
                Map.of("receiverId", doctorUserId, "content", "好的，谢谢医生"), 200);
        assertThat(reply.path("data").path("senderUserId").asLong()).isEqualTo(patientUserId);

        JsonNode doctorMessages = getJson("/api/doctor/care/" + patientUserId + "/messages", doctorToken, 200);
        assertThat(doctorMessages.path("data").toString()).contains("好的，谢谢医生");

        // 非医生账号不能作为接收方
        postJson("/api/patient/care/messages", patientToken,
                Map.of("receiverId", adminUserId, "content", "给管理员"), 400);

        // 无接诊关系的患者不能给该医生发消息
        long otherPatientId = registerPatient("13900000003");
        String otherToken = loginAs("13900000003", "demo1234");
        JsonNode denied = postJson("/api/patient/care/messages", otherToken,
                Map.of("receiverId", doctorUserId, "content", "无关系"), 403);
        assertThat(denied.path("code").asInt()).isEqualTo(40301);
        assertThat(otherPatientId).isPositive();
    }

    @Test
    @DisplayName("随访摘要：规则拼接、WORSE 重点提示、最多 3 条、无 Key 降级")
    void followUpSummaryRuleAndFallback() throws Exception {
        JsonNode summary = postJson("/api/doctor/care/followup-summary", doctorToken,
                Map.of("feedbacks", List.of(
                        Map.of("symptomChange", "WORSE", "symptomNote", "头晕加重",
                                "medicationAdherence", "OCCASIONAL_MISSED", "medicationNote", "有时忘记",
                                "rechecked", false, "metricSnapshot", "血压 158/96 mmHg",
                                "note", "最近睡眠差", "createdAt", "2026-12-16T09:00:00"),
                        Map.of("symptomChange", "SAME", "symptomNote", "第2次"),
                        Map.of("symptomChange", "BETTER", "symptomNote", "第3次"),
                        Map.of("symptomChange", "SAME", "symptomNote", "第4次"))), 200);
        JsonNode data = summary.path("data");
        assertThat(data.path("source").asText()).isEqualTo("rule");
        assertThat(data.path("degraded").asBoolean()).isTrue();
        String text = data.path("summary").asText();
        assertThat(text).contains("最近 3 条随访反馈").contains("症状较前加重")
                .contains("偶尔漏服").contains("尚未复查").contains("血压 158/96 mmHg")
                .contains("重点查看").doesNotContain("第4次");
        assertThat(data.path("disclaimer").asText()).contains("不构成诊断或用药建议");

        JsonNode empty = postJson("/api/doctor/care/followup-summary", doctorToken,
                Map.of("feedbacks", List.of()), 200);
        assertThat(empty.path("data").path("summary").asText()).isEqualTo("暂无随访反馈。");
        assertThat(empty.path("data").path("source").asText()).isEqualTo("rule");

        // 患者不能调用摘要接口
        postJson("/api/doctor/care/followup-summary", patientToken,
                Map.of("feedbacks", List.of()), 403);
    }
}
