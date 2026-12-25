package com.zhidao;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.entity.AccessAudit;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.FamilyMember;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.AccessAuditMapper;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.FamilyMemberMapper;
import com.zhidao.mapper.MedicalRecordMapper;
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
 * 医生工作台 30 天接诊窗口、审计、今日队列、完成就诊与接诊记录写回。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DoctorWorkflowIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private BookingOrderMapper bookingMapper;

    @Autowired
    private DoctorMapper doctorMapper;

    @Autowired
    private MedicalRecordMapper recordMapper;

    @Autowired
    private AccessAuditMapper auditMapper;

    @Autowired
    private FamilyMemberMapper memberMapper;

    private String doctorToken;
    private String patientToken;
    private long doctorUserId;
    private long patientId;
    private long todayBookingId;
    private long otherDoctorBookingId;

    @BeforeEach
    void setup() throws Exception {
        patientToken = loginAs("demo", "demo1234");
        doctorToken = loginAs("doctor", "demo1234");
        doctorUserId = user("doctor").getId();
        patientId = user("demo").getId();

        Doctor bind = new Doctor();
        bind.setId(1L);
        bind.setUserId(doctorUserId);
        doctorMapper.updateById(bind);

        BookingOrder today = insertBooking(patientId, 1L, null,
                LocalDate.now().atTime(10, 0), BookingOrder.STATUS_CONFIRMED, null);
        todayBookingId = today.getId();
        // 同一天但属于其他医生的预约：不应出现在我的队列
        otherDoctorBookingId = insertBooking(patientId, 2L, null,
                LocalDate.now().atTime(11, 0), BookingOrder.STATUS_CONFIRMED, null).getId();
        // 已取消预约不出现在队列
        insertBooking(patientId, 1L, null,
                LocalDate.now().atTime(15, 0), BookingOrder.STATUS_CANCELLED, null);
    }

    private SysUser user(String username) {
        return userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
    }

    private String loginAs(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data").path("token").asText();
    }

    private BookingOrder insertBooking(long userId, long doctorId, Long memberId,
                                       LocalDateTime visitTime, String status, String externalNo) {
        BookingOrder b = new BookingOrder();
        b.setUserId(userId);
        b.setMemberId(memberId);
        b.setDoctorId(doctorId);
        b.setHospitalCode("Z2-JFL");
        b.setDepartment("心血管内科");
        b.setVisitTime(visitTime);
        b.setStatus(status);
        b.setExternalOrderNo(externalNo);
        b.setVersion(0);
        bookingMapper.insert(b);
        return b;
    }

    private long countAudit(String action) {
        Long n = auditMapper.selectCount(new LambdaQueryWrapper<AccessAudit>()
                .eq(AccessAudit::getAction, action));
        return n == null ? 0 : n;
    }

    private String registerPatient(String phone) throws Exception {
        String body = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "name", "窗口外患者", "phone", phone,
                                "password", "demo1234", "agreed", true))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data").path("token").asText();
    }

    @Test
    @DisplayName("今日队列只包含本人名下当日未取消预约；完成就诊写 DOCTOR_COMPLETE 审计")
    void queueAndCompleteWithAudit() throws Exception {
        String body = mvc.perform(get("/api/doctor/queue")
                        .param("date", LocalDate.now().toString())
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode data = json.readTree(body).path("data");
        List<Long> ids = new java.util.ArrayList<>();
        for (JsonNode item : data) ids.add(item.path("bookingId").asLong());
        assertThat(ids).contains(todayBookingId);
        assertThat(ids).doesNotContain(otherDoctorBookingId);
        assertThat(ids).hasSize(1);

        // 操作其他医生预约 → 403 + DOCTOR_DENIED
        mvc.perform(post("/api/doctor/queue/" + otherDoctorBookingId + "/complete")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isForbidden());
        assertThat(countAudit(AccessAudit.ACTION_DOCTOR_DENIED)).isGreaterThanOrEqualTo(1);

        String completed = mvc.perform(post("/api/doctor/queue/" + todayBookingId + "/complete")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(completed).path("data").path("status").asText()).isEqualTo("COMPLETED");
        assertThat(countAudit(AccessAudit.ACTION_DOCTOR_COMPLETE)).isEqualTo(1);

        // 重复完成 → 409
        mvc.perform(post("/api/doctor/queue/" + todayBookingId + "/complete")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("写接诊记录继承预约 memberId 并写 DOCTOR_NOTE；患者可在我病历看到")
    void writeNoteInheritsMemberAndAudit() throws Exception {
        FamilyMember m = new FamilyMember();
        m.setOwnerUserId(patientId);
        m.setName("成员-" + System.nanoTime());
        m.setAllergyJson("[]");
        m.setChronicJson("[]");
        m.setMedicationJson("[]");
        memberMapper.insert(m);
        long memberBookingId = insertBooking(patientId, 1L, m.getId(),
                LocalDate.now().atTime(14, 0), BookingOrder.STATUS_CONFIRMED, null).getId();

        String body = mvc.perform(post("/api/doctor/queue/" + memberBookingId + "/notes")
                        .header("Authorization", "Bearer " + doctorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "diagnosisBrief", "高血压随访", "note", "建议继续监测血压"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode data = json.readTree(body).path("data");
        long recordId = data.path("id").asLong();
        assertThat(data.path("source").asText()).isEqualTo("DOCTOR");
        assertThat(data.path("diagnosisBrief").asText()).isEqualTo("高血压随访");

        MedicalRecord saved = recordMapper.selectById(recordId);
        assertThat(saved.getMemberId()).isEqualTo(m.getId());
        assertThat(saved.getOcrText()).contains("建议继续监测血压");
        assertThat(countAudit(AccessAudit.ACTION_DOCTOR_NOTE)).isEqualTo(1);

        // 患者按成员上下文可见该记录
        String records = mvc.perform(get("/api/patient/records")
                        .header("Authorization", "Bearer " + patientToken)
                        .header("X-Member-Id", String.valueOf(m.getId())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(records).contains("\"id\":" + recordId);
    }

    @Test
    @DisplayName("窗口内可查详情/单份病历并写 DOCTOR_VIEW；窗口外患者 403 且写 DOCTOR_DENIED")
    void windowAndAudit() throws Exception {
        MedicalRecord rec = new MedicalRecord();
        rec.setUserId(patientId);
        rec.setHospitalCode("Z2-JFL");
        rec.setVisitDate(LocalDate.now());
        rec.setDepartment("心血管内科");
        rec.setDiagnosisBrief("复诊");
        rec.setSource("UPLOAD");
        recordMapper.insert(rec);

        mvc.perform(get("/api/doctor/patients/" + patientId)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk());
        assertThat(countAudit(AccessAudit.ACTION_DOCTOR_VIEW)).isEqualTo(1);

        mvc.perform(get("/api/doctor/patients/" + patientId + "/records/" + rec.getId())
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk());
        assertThat(countAudit(AccessAudit.ACTION_DOCTOR_VIEW)).isEqualTo(2);

        long deniedBefore = countAudit(AccessAudit.ACTION_DOCTOR_DENIED);
        // 窗口外患者：只有 40 天前的预约（或根本没有预约）
        String phone = "138" + String.format("%08d", Math.abs(System.nanoTime() % 100_000_000L));
        String otherToken = registerPatient(phone);
        // 手机号即 username，用它查新患者 userId
        long otherId = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, phone)).getId();
        insertBooking(otherId, 1L, null, LocalDateTime.now().minusDays(40),
                BookingOrder.STATUS_CONFIRMED, null);

        mvc.perform(get("/api/doctor/patients/" + otherId)
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isForbidden());
        assertThat(countAudit(AccessAudit.ACTION_DOCTOR_DENIED)).isEqualTo(deniedBefore + 1);

        MedicalRecord otherRec = new MedicalRecord();
        otherRec.setUserId(otherId);
        otherRec.setHospitalCode("Z2-JFL");
        otherRec.setVisitDate(LocalDate.now().minusDays(40));
        otherRec.setDiagnosisBrief("旧病历");
        otherRec.setSource("UPLOAD");
        recordMapper.insert(otherRec);

        mvc.perform(get("/api/doctor/patients/" + otherId + "/records/" + otherRec.getId())
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isForbidden());
        assertThat(countAudit(AccessAudit.ACTION_DOCTOR_DENIED)).isEqualTo(deniedBefore + 2);

        // 列表按窗口收敛
        String list = mvc.perform(get("/api/doctor/patients")
                        .param("page", "1").param("size", "50")
                        .header("Authorization", "Bearer " + doctorToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Long> listedUserIds = new java.util.ArrayList<>();
        for (JsonNode item : json.readTree(list).path("data").path("records")) {
            listedUserIds.add(item.path("userId").asLong());
        }
        assertThat(listedUserIds).contains(patientId).doesNotContain(otherId);
        assertThat(otherToken).isNotBlank();
    }
}
