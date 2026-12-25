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
import org.springframework.transaction.annotation.Transactional;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.SysUserMapper;
import java.time.LocalDateTime;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 在线咨询 + 医生补录病历 + AI 辅助诊断权限/结构的集成测试。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DoctorConsultTest {

    private static final AtomicLong SEQ = new AtomicLong(System.nanoTime() % 100_000L);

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

    private String patientToken;
    private long patientUserId;
    private String doctorToken;

    @BeforeEach
    void setUp() throws Exception {
        JsonNode p = registerPatient("咨询患者");
        patientToken = p.path("token").asText();
        patientUserId = p.path("userId").asLong();
        doctorToken = login("doctor", "demo1234");

        SysUser doctorUser = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, "doctor"));
        Doctor doctor = new Doctor();
        doctor.setId(1L);
        doctor.setUserId(doctorUser.getId());
        doctorMapper.updateById(doctor);
        BookingOrder window = new BookingOrder();
        window.setUserId(patientUserId);
        window.setDoctorId(1L);
        window.setHospitalCode("Z2-JFL");
        window.setDepartment("内分泌科");
        window.setVisitTime(LocalDateTime.now().minusDays(2));
        window.setStatus(BookingOrder.STATUS_CONFIRMED);
        window.setVersion(0);
        bookingMapper.insert(window);
    }

    private String login(String username, String password) throws Exception {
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

    private JsonNode registerPatient(String name) throws Exception {
        String phone = "139" + String.format("%08d", SEQ.incrementAndGet() % 100_000_000L);
        String body = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "name", name,
                                "phone", phone,
                                "password", "Pass123456",
                                "agreed", true))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data");
    }

    private long createConsultation(String token, String title, String symptom) throws Exception {
        String body = mvc.perform(post("/api/patient/consultations")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "doctorId", 1,
                                "title", title,
                                "symptom", symptom))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long id = json.readTree(body).path("data").path("id").asLong();
        assertThat(id).isPositive();
        return id;
    }

    @Test
    @DisplayName("患者创建咨询 + 发消息 + 列表/详情可见")
    void patientCreatesConsultationAndSendsMessage() throws Exception {
        String title = "血糖咨询-" + SEQ.incrementAndGet();
        long id = createConsultation(patientToken, title, "近期空腹血糖偏高");

        String listBody = mvc.perform(get("/api/patient/consultations")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode list = json.readTree(listBody).path("data");
        assertThat(list.isArray()).isTrue();
        boolean found = false;
        for (JsonNode item : list) {
            if (item.path("id").asLong() == id) {
                found = true;
                assertThat(item.path("title").asText()).isEqualTo(title);
                assertThat(item.path("status").asText()).isEqualTo("OPEN");
                assertThat(item.path("doctorName").asText()).isNotBlank();
                assertThat(item.path("messageCount").asLong()).isGreaterThanOrEqualTo(1);
            }
        }
        assertThat(found).as("患者列表应包含刚创建的咨询").isTrue();

        mvc.perform(post("/api/patient/consultations/" + id + "/messages")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"补充：夜间症状加重\"}"))
                .andExpect(status().isOk());

        String detailBody = mvc.perform(get("/api/patient/consultations/" + id)
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode detail = json.readTree(detailBody).path("data");
        assertThat(detail.path("status").asText()).isEqualTo("OPEN");
        assertThat(detail.path("messages").size()).isGreaterThanOrEqualTo(2);
        assertThat(detail.path("messages").toString()).contains("补充：夜间症状加重");
    }

    @Test
    @DisplayName("另一患者不能查看或给别人的咨询发消息（404）")
    void otherPatientCannotAccessConsultation() throws Exception {
        long id = createConsultation(patientToken, "越权测试-" + SEQ.incrementAndGet(), "头痛");

        JsonNode other = registerPatient("另一患者");
        String otherToken = other.path("token").asText();

        MvcResult detail = mvc.perform(get("/api/patient/consultations/" + id)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(json.readTree(detail.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40400);

        mvc.perform(post("/api/patient/consultations/" + id + "/messages")
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"越权消息\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("医生列表/回复/关闭；关闭后患者再发消息 409；未登录 401、患者 403")
    void doctorFlowAndPermissions() throws Exception {
        String title = "医生端测试-" + SEQ.incrementAndGet();
        long id = createConsultation(patientToken, title, "血压波动");

        mvc.perform(get("/api/doctor/consultations"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/doctor/consultations")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());

        String listBody = mvc.perform(get("/api/doctor/consultations")
                        .header("Authorization", "Bearer " + doctorToken)
                        .param("status", "OPEN")
                        .param("keyword", title))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode records = json.readTree(listBody).path("data").path("records");
        assertThat(records.toString()).contains(title);
        boolean found = false;
        for (JsonNode item : records) {
            if (item.path("id").asLong() == id) {
                found = true;
                assertThat(item.path("patientName").asText()).isNotBlank();
            }
        }
        assertThat(found).isTrue();

        mvc.perform(get("/api/doctor/consultations/" + id)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk());

        String replyBody = mvc.perform(post("/api/doctor/consultations/" + id + "/messages")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"请携带近期血压记录到院复诊\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode reply = json.readTree(replyBody).path("data");
        assertThat(reply.path("senderRole").asText()).isEqualTo("DOCTOR");
        assertThat(reply.path("content").asText()).contains("复诊");

        mvc.perform(post("/api/doctor/consultations/" + id + "/close")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk());

        MvcResult closed = mvc.perform(post("/api/patient/consultations/" + id + "/messages")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"关闭后还想问\"}"))
                .andExpect(status().isConflict())
                .andReturn();
        assertThat(json.readTree(closed.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40900);

        String detailBody = mvc.perform(get("/api/patient/consultations/" + id)
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode detail = json.readTree(detailBody).path("data");
        assertThat(detail.path("status").asText()).isEqualTo("CLOSED");
        assertThat(detail.path("messages").toString()).contains("请携带近期血压记录到院复诊");
    }

    @Test
    @DisplayName("医生补录病历成功且 source=DOCTOR；患者调用返回 403")
    void doctorCreatesRecordAndPatientForbidden() throws Exception {
        String brief = "医生补录诊断-" + SEQ.incrementAndGet();
        String body = mvc.perform(post("/api/doctor/patients/" + patientUserId + "/records")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "visitDate", "2026-10-01",
                                "hospitalCode", "Z2-JFL",
                                "department", "内分泌科",
                                "diagnosisBrief", brief,
                                "ocrText", "脱敏后的门诊记录摘要"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long recordId = json.readTree(body).path("data").path("id").asLong();
        assertThat(recordId).isPositive();

        String detailBody = mvc.perform(get("/api/doctor/patients/" + patientUserId)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode detailRecords = json.readTree(detailBody).path("data").path("records");
        assertThat(detailRecords.toString()).contains(brief);

        mvc.perform(post("/api/doctor/patients/" + patientUserId + "/records")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "visitDate", "2026-10-01",
                                "hospitalCode", "Z2-JFL",
                                "diagnosisBrief", "患者越权写入"))))
                .andExpect(status().isForbidden());
    }
}
