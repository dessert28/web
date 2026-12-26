package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.entity.BookingOrder;
import com.zhidao.mapper.BookingOrderMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AdminScopeIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private BookingOrderMapper bookingMapper;

    private String login(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of(
                                "username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data").path("token").asText();
    }

    @Test
    @DisplayName("院区管理员只能看绑定的院区；平台级管理接口返回 403")
    void scopedAdminIsRestrictedToBoundHospitals() throws Exception {
        String platformToken = login("admin", "demo1234");
        String username = "scope" + (System.nanoTime() % 100000000L);
        String password = "scope1234";

        String created = mvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + platformToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of(
                                "username", username,
                                "displayName", "院区管理员",
                                "password", password,
                                "role", "ADMIN",
                                "hospitalCodes", java.util.List.of("Z2-BJ")))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long userId = json.readTree(created).path("data").path("id").asLong();

        try {
            String scopedToken = login(username, password);

            String scopeBody = mvc.perform(get("/api/admin/scope")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            JsonNode scopeData = json.readTree(scopeBody).path("data");
            assertThat(scopeData.path("platform").asBoolean()).isFalse();
            assertThat(scopeData.path("hospitalCodes").toString()).contains("Z2-BJ");

            String overview = mvc.perform(get("/api/admin/stats/overview")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(json.readTree(overview).path("data").hasNonNull("userCount")).isFalse();

            mvc.perform(get("/api/admin/stats/overview")
                            .param("hospitalCode", "Z2-BJ")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isOk());

            mvc.perform(get("/api/admin/stats/overview")
                            .param("hospitalCode", "Z2-JFL")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isForbidden());

            String hospitals = mvc.perform(get("/api/admin/hospitals")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(hospitals).contains("Z2-BJ").doesNotContain("Z2-JFL");

            mvc.perform(get("/api/admin/hospitals/Z2-JFL/places")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isForbidden());

            String doctors = mvc.perform(get("/api/admin/doctors")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(doctors).doesNotContain("Z2-JFL");

            mvc.perform(get("/api/admin/departments")
                            .param("hospitalCode", "Z2-JFL")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isForbidden());
            for (String path : List.of("/api/admin/stats/roles", "/api/admin/roles",
                    "/api/admin/knowledge/documents", "/api/doctor/queue")) {
                mvc.perform(get(path).header("Authorization", "Bearer " + scopedToken))
                        .andExpect(status().isForbidden());
            }

            String hisCreds = mvc.perform(get("/api/admin/his/credentials")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(hisCreds).doesNotContain("z2jfl-demo-key");
            mvc.perform(post("/api/admin/his/credentials")
                            .header("Authorization", "Bearer " + scopedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(java.util.Map.of(
                                    "hospitalCode", "Z2-JFL", "label", "TEST"))))
                    .andExpect(status().isForbidden());

            mvc.perform(get("/api/admin/users")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isForbidden());

            mvc.perform(post("/api/admin/hospitals")
                            .header("Authorization", "Bearer " + scopedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"hospitalCode\":\"Z2-NEW\",\"name\":\"测试院区\"}"))
                    .andExpect(status().isForbidden());

            // 院区管理员可以管理本院区公告，但不能发布全院/别院区公告
            mvc.perform(post("/api/admin/notices")
                            .header("Authorization", "Bearer " + scopedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(java.util.Map.of(
                                    "title", "越权公告",
                                    "content", "x",
                                    "status", "DRAFT",
                                    "hospitalCode", "Z2-JFL"))))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/admin/notices")
                            .header("Authorization", "Bearer " + scopedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(java.util.Map.of(
                                    "title", "全院公告越权",
                                    "content", "x",
                                    "status", "DRAFT"))))
                    .andExpect(status().isForbidden());

            String title = "滨江院区公告-" + username;
            mvc.perform(post("/api/admin/notices")
                            .header("Authorization", "Bearer " + scopedToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(java.util.Map.of(
                                    "title", title,
                                    "content", "滨江院区周末停诊",
                                    "level", "INFO",
                                    "pinned", false,
                                    "status", "PUBLISHED",
                                    "hospitalCode", "Z2-BJ"))))
                    .andExpect(status().isOk());
            String noticeList = mvc.perform(get("/api/admin/notices")
                            .header("Authorization", "Bearer " + scopedToken))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(noticeList).contains(title).doesNotContain("Z2-JFL");
            JsonNode noticeRecords = json.readTree(noticeList).path("data").path("records");
            for (JsonNode n : noticeRecords) {
                if (title.equals(n.path("title").asText())) {
                    mvc.perform(delete("/api/admin/notices/" + n.path("id").asLong())
                            .header("Authorization", "Bearer " + scopedToken));
                }
            }
        } finally {
            mvc.perform(delete("/api/admin/users/" + userId)
                    .header("Authorization", "Bearer " + platformToken));
        }
    }

    @Test
    @DisplayName("家庭成员切换：档案/病历/预约按成员归属，本人数据不混入")
    void familyMemberScopesRecordsAndBookings() throws Exception {
        String token = login("demo", "demo1234");
        String memberBody = mvc.perform(post("/api/patient/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of(
                                "name", "张小宝",
                                "relation", "儿子",
                                "birthYear", 2018,
                                "gender", "MALE",
                                "allergies", "花粉",
                                "chronics", "",
                                "medications", ""))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long memberId = json.readTree(memberBody).path("data").path("id").asLong();
        try {
            String profile = mvc.perform(get("/api/patient/profile")
                            .header("Authorization", "Bearer " + token)
                            .header("X-Member-Id", String.valueOf(memberId)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            JsonNode p = json.readTree(profile).path("data");
            assertThat(p.path("birthYear").asInt()).isEqualTo(2018);
            assertThat(p.path("allergies").toString()).contains("花粉");

            String record = mvc.perform(post("/api/patient/records")
                            .header("Authorization", "Bearer " + token)
                            .header("X-Member-Id", String.valueOf(memberId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(java.util.Map.of(
                                    "hospitalCode", "Z2-JFL",
                                    "visitDate", LocalDate.now().toString(),
                                    "department", "儿科",
                                    "diagnosisBrief", "成员测试记录",
                                    "ocrText", "成员测试正文"))))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            long recordId = json.readTree(record).path("data").path("id").asLong();

            String memberRecords = mvc.perform(get("/api/patient/records")
                            .header("Authorization", "Bearer " + token)
                            .header("X-Member-Id", String.valueOf(memberId)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(memberRecords).contains("成员测试记录");

            String selfRecords = mvc.perform(get("/api/patient/records")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(selfRecords).doesNotContain("成员测试记录");

        } finally {
            mvc.perform(delete("/api/patient/members/" + memberId)
                    .header("Authorization", "Bearer " + token));
        }
    }

    @Test
    @DisplayName("预约单更新走乐观锁：旧版本写入影响 0 行")
    void bookingOrderUpdateUsesOptimisticLock() {
        BookingOrder order = new BookingOrder();
        order.setUserId(1L);
        order.setHospitalCode("Z2-JFL");
        order.setDepartment("内分泌科");
        order.setVisitTime(LocalDateTime.now().plusDays(20));
        order.setStatus(BookingOrder.STATUS_CREATED);
        order.setVersion(0);
        bookingMapper.insert(order);

        try {
            BookingOrder first = bookingMapper.selectById(order.getId());
            BookingOrder second = bookingMapper.selectById(order.getId());

            first.setRemark("第一次修改");
            assertThat(bookingMapper.updateById(first)).isEqualTo(1);

            second.setRemark("基于旧版本的修改");
            assertThat(bookingMapper.updateById(second))
                    .as("旧版本写入必须影响 0 行，Service 据此返回 409")
                    .isEqualTo(0);
        } finally {
            bookingMapper.deleteById(order.getId());
        }
    }
}
