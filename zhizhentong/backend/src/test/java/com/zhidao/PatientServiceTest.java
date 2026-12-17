package com.zhidao;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.ChatRoomMessage;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.ChatRoomMessageMapper;
import com.zhidao.mapper.SharedResourceMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.mapper.VisitEvaluationMapper;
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
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 患者中心与公共服务接口集成测试。
 *
 * <p>覆盖：公开资源只返回 enabled、聊天室认证与发送人快照、评价归属 /
 * 状态 / 重复校验，以及管理端资源与聊天消息的筛选、分页、增删改与权限边界。
 */
@SpringBootTest
@AutoConfigureMockMvc
class PatientServiceTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private BookingOrderMapper bookingMapper;

    @Autowired
    private VisitEvaluationMapper evaluationMapper;

    @Autowired
    private SharedResourceMapper resourceMapper;

    @Autowired
    private ChatRoomMessageMapper chatMessageMapper;

    private String patientToken;
    private String adminToken;
    private long demoUserId;
    private long adminUserId;

    @BeforeEach
    void login() throws Exception {
        patientToken = loginAs("demo", "demo1234");
        adminToken = loginAs("admin", "demo1234");
        SysUser demo = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, "demo"));
        SysUser admin = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, "admin"));
        demoUserId = demo.getId();
        adminUserId = admin.getId();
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

    private JsonNode getJson(String path, String token, Object... params) throws Exception {
        var req = get(path).header("Authorization", "Bearer " + token);
        for (int i = 0; i + 1 < params.length; i += 2) {
            req = req.param(String.valueOf(params[i]), String.valueOf(params[i + 1]));
        }
        String body = mvc.perform(req)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body).path("data");
    }

    private long insertBooking(long userId, String status) {
        BookingOrder b = new BookingOrder();
        b.setUserId(userId);
        b.setHospitalCode("Z2-JFL");
        b.setDepartment("内分泌科");
        b.setVisitTime(LocalDateTime.now().plusDays(3));
        b.setStatus(status);
        bookingMapper.insert(b);
        return b.getId();
    }

    /* ============================ 公开资源 ============================ */

    @Test
    @DisplayName("未登录可读公共资源，且只返回已启用项")
    void publicResourcesOnlyEnabledAndPublic() throws Exception {
        String body = mvc.perform(get("/api/services/resources"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode data = json.readTree(body).path("data");
        assertThat(data.isArray()).isTrue();
        for (JsonNode r : data) {
            assertThat(r.path("enabled").asBoolean()).isTrue();
            assertThat(r.path("title").asText()).isNotBlank();
        }

        JsonNode bj = getJson("/api/services/resources", patientToken, "hospitalCode", "Z2-BJ");
        for (JsonNode r : bj) {
            assertThat(r.path("hospitalCode").asText()).isEqualTo("Z2-BJ");
        }

        long uid = System.nanoTime();
        String title = "隐藏资源-" + uid;
        String createBody = json.writeValueAsString(Map.of(
                "hospitalCode", "Z2-JFL",
                "title", title,
                "resourceType", "GUIDE",
                "description", "仅管理端可见",
                "url", "/services",
                "enabled", false));
        String created = mvc.perform(post("/api/admin/resources")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long id = json.readTree(created).path("data").path("id").asLong();
        assertThat(id).isPositive();

        try {
            // 禁用资源不出现在患者端
            JsonNode hidden = getJson("/api/services/resources", patientToken, "keyword", title);
            assertThat(hidden.size()).isZero();

            // 管理端启用后患者端可见
            String updateBody = json.writeValueAsString(Map.of(
                    "hospitalCode", "Z2-JFL",
                    "title", title + "-已启用",
                    "resourceType", "GUIDE",
                    "description", "现已公开",
                    "url", "/services",
                    "enabled", true));
            mvc.perform(put("/api/admin/resources/" + id)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(updateBody))
                    .andExpect(status().isOk());

            JsonNode visible = getJson("/api/services/resources", patientToken, "keyword", title);
            assertThat(visible.size()).isEqualTo(1);
            assertThat(visible.get(0).path("id").asLong()).isEqualTo(id);
            assertThat(visible.get(0).path("title").asText()).isEqualTo(title + "-已启用");
        } finally {
            resourceMapper.deleteById(id);
        }
    }

    /* ============================ 聊天室 ============================ */

    @Test
    @DisplayName("聊天室读写需要登录；登录后发送成功且发送人取自当前用户")
    void chatMessageAuthAndSender() throws Exception {
        mvc.perform(get("/api/services/chat-messages").param("hospitalCode", "Z2-JFL"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/services/chat-messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hospitalCode\":\"Z2-JFL\",\"content\":\"匿名不能发\"}"))
                .andExpect(status().isUnauthorized());

        long uid = System.nanoTime();
        String content = "集成测试消息-" + uid;
        String resp = mvc.perform(post("/api/services/chat-messages")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "hospitalCode", "Z2-JFL",
                                "content", "  " + content + "  "))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode created = json.readTree(resp).path("data");
        long messageId = created.path("id").asLong();
        assertThat(messageId).isPositive();
        assertThat(created.path("content").asText()).isEqualTo(content);
        assertThat(created.path("senderId").asLong()).isEqualTo(demoUserId);
        assertThat(created.path("senderName").asText()).isEqualTo("demo");
        assertThat(created.path("senderRole").asText()).isEqualTo("PATIENT");

        try {
            JsonNode list = getJson("/api/services/chat-messages", patientToken,
                    "hospitalCode", "Z2-JFL", "limit", 100);
            assertThat(list.isArray()).isTrue();
            long prev = -1;
            boolean found = false;
            for (JsonNode m : list) {
                long id = m.path("id").asLong();
                assertThat(id).isGreaterThan(prev);
                prev = id;
                if (id == messageId) {
                    found = true;
                    assertThat(m.path("content").asText()).isEqualTo(content);
                }
            }
            assertThat(found).isTrue();

            // limit 越界被夹到 1
            JsonNode limited = getJson("/api/services/chat-messages", patientToken,
                    "hospitalCode", "Z2-JFL", "limit", 0);
            assertThat(limited.size()).isEqualTo(1);
        } finally {
            chatMessageMapper.deleteById(messageId);
        }

        // 院区不存在 -> 404
        MvcResult notFound = mvc.perform(post("/api/services/chat-messages")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hospitalCode\":\"NO-SUCH\",\"content\":\"测试\"}"))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(json.readTree(notFound.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40400);

        // 空内容 -> 400
        mvc.perform(post("/api/services/chat-messages")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hospitalCode\":\"Z2-JFL\",\"content\":\"   \"}"))
                .andExpect(status().isBadRequest());
    }

    /* ============================ 就医评价 ============================ */

    @Test
    @DisplayName("评价归属、取消状态、重复评价与评分越界校验")
    void evaluationRules() throws Exception {
        // 未登录 401
        mvc.perform(get("/api/patient/evaluations")).andExpect(status().isUnauthorized());

        JsonNode mine = getJson("/api/patient/evaluations", patientToken);
        assertThat(mine.isArray()).isTrue();

        long ownBooking = insertBooking(demoUserId, BookingOrder.STATUS_CONFIRMED);
        long cancelledBooking = insertBooking(demoUserId, BookingOrder.STATUS_CANCELLED);
        long foreignBooking = insertBooking(adminUserId, BookingOrder.STATUS_CONFIRMED);
        Long evaluationId = null;
        try {
            // 成功创建
            String createBody = json.writeValueAsString(Map.of(
                    "bookingId", ownBooking,
                    "rating", 5,
                    "content", "  医生讲解清楚  "));
            String created = mvc.perform(post("/api/patient/evaluations")
                            .header("Authorization", "Bearer " + patientToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            evaluationId = json.readTree(created).path("data").path("id").asLong();
            assertThat(evaluationId).isPositive();

            // 同一预约再次评价 -> 409
            MvcResult dup = mvc.perform(post("/api/patient/evaluations")
                            .header("Authorization", "Bearer " + patientToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andExpect(status().isConflict())
                    .andReturn();
            assertThat(json.readTree(dup.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("code").asInt()).isEqualTo(40900);

            // 取消的预约 -> 400
            MvcResult cancelled = mvc.perform(post("/api/patient/evaluations")
                            .header("Authorization", "Bearer " + patientToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "bookingId", cancelledBooking,
                                    "rating", 4))))
                    .andExpect(status().isBadRequest())
                    .andReturn();
            assertThat(json.readTree(cancelled.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("code").asInt()).isEqualTo(40000);

            // 别人的预约 -> 404
            MvcResult foreign = mvc.perform(post("/api/patient/evaluations")
                            .header("Authorization", "Bearer " + patientToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "bookingId", foreignBooking,
                                    "rating", 4))))
                    .andExpect(status().isNotFound())
                    .andReturn();
            assertThat(json.readTree(foreign.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .path("code").asInt()).isEqualTo(40400);

            // 不存在的预约 -> 404
            mvc.perform(post("/api/patient/evaluations")
                            .header("Authorization", "Bearer " + patientToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"bookingId\":999999999,\"rating\":4}"))
                    .andExpect(status().isNotFound());

            // 评分越界 -> 400
            mvc.perform(post("/api/patient/evaluations")
                            .header("Authorization", "Bearer " + patientToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "bookingId", ownBooking,
                                    "rating", 6))))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/api/patient/evaluations")
                            .header("Authorization", "Bearer " + patientToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "bookingId", ownBooking,
                                    "rating", 0))))
                    .andExpect(status().isBadRequest());

            // 评价列表包含刚创建的一条
            JsonNode after = getJson("/api/patient/evaluations", patientToken);
            boolean found = false;
            for (JsonNode e : after) {
                if (e.path("id").asLong() == evaluationId) {
                    found = true;
                    assertThat(e.path("bookingId").asLong()).isEqualTo(ownBooking);
                    assertThat(e.path("rating").asInt()).isEqualTo(5);
                    assertThat(e.path("content").asText()).isEqualTo("医生讲解清楚");
                    assertThat(e.path("hospitalCode").asText()).isEqualTo("Z2-JFL");
                    assertThat(e.path("department").asText()).isEqualTo("内分泌科");
                }
            }
            assertThat(found).isTrue();

            // 按医生查询汇总接口可用
            JsonNode byDoctor = getJson("/api/patient/evaluations/by-doctor/1", patientToken);
            assertThat(byDoctor.path("evaluations").isArray()).isTrue();
            assertThat(byDoctor.has("averageRating")).isTrue();
            assertThat(byDoctor.has("count")).isTrue();
        } finally {
            if (evaluationId != null) {
                evaluationMapper.deleteById(evaluationId);
            }
            bookingMapper.deleteById(ownBooking);
            bookingMapper.deleteById(cancelledBooking);
            bookingMapper.deleteById(foreignBooking);
        }
    }

    /* ============================ 管理端 ============================ */

    @Test
    @DisplayName("管理端资源分页、多条件筛选、创建更新删除")
    void adminResourceCrudAndFilters() throws Exception {
        long uid = System.nanoTime();
        String titleA = "测试资源A-" + uid + " 抽血须知";
        String titleB = "测试资源B-" + uid + " 饮食手册";

        long idA = createResource(Map.of(
                "hospitalCode", "Z2-JFL", "title", titleA, "resourceType", "GUIDE",
                "description", "A 简介", "url", "/services", "enabled", true));
        long idB = createResource(Map.of(
                "hospitalCode", "Z2-BJ", "title", titleB, "resourceType", "EDUCATION",
                "description", "B 简介", "url", "", "enabled", true));

        try {
            JsonNode filtered = getJson("/api/admin/resources", adminToken,
                    "hospitalCode", "Z2-JFL", "resourceType", "GUIDE",
                    "keyword", String.valueOf(uid), "page", 1, "size", 10);
            assertThat(filtered.path("total").asLong()).isEqualTo(1);
            assertThat(filtered.path("records").size()).isEqualTo(1);
            assertThat(filtered.path("records").get(0).path("id").asLong()).isEqualTo(idA);

            JsonNode page1 = getJson("/api/admin/resources", adminToken,
                    "keyword", String.valueOf(uid), "page", 1, "size", 1);
            assertThat(page1.path("total").asLong()).isEqualTo(2);
            assertThat(page1.path("records").size()).isEqualTo(1);
            JsonNode page2 = getJson("/api/admin/resources", adminToken,
                    "keyword", String.valueOf(uid), "page", 2, "size", 1);
            assertThat(page2.path("records").size()).isEqualTo(1);
            assertThat(page2.path("records").get(0).path("id").asLong())
                    .isNotEqualTo(page1.path("records").get(0).path("id").asLong());

            // 更新标题并禁用
            String updatedTitle = "测试资源C-" + uid + " 已更新";
            mvc.perform(put("/api/admin/resources/" + idA)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of(
                                    "hospitalCode", "Z2-JFL",
                                    "title", updatedTitle,
                                    "resourceType", "GUIDE",
                                    "description", "已更新",
                                    "url", "/services",
                                    "enabled", false))))
                    .andExpect(status().isOk());

            JsonNode afterUpdate = getJson("/api/admin/resources", adminToken,
                    "hospitalCode", "Z2-JFL", "keyword", String.valueOf(uid));
            assertThat(afterUpdate.path("total").asLong()).isEqualTo(1);
            JsonNode rec = afterUpdate.path("records").get(0);
            assertThat(rec.path("title").asText()).isEqualTo(updatedTitle);
            assertThat(rec.path("enabled").asBoolean()).isFalse();

            // 患者端只剩启用中的 B
            JsonNode pub = getJson("/api/services/resources", patientToken, "keyword", String.valueOf(uid));
            assertThat(pub.size()).isEqualTo(1);
            assertThat(pub.get(0).path("id").asLong()).isEqualTo(idB);

            // 删除
            mvc.perform(delete("/api/admin/resources/" + idA)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            mvc.perform(delete("/api/admin/resources/" + idB)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            JsonNode afterDelete = getJson("/api/admin/resources", adminToken,
                    "keyword", String.valueOf(uid));
            assertThat(afterDelete.path("total").asLong()).isZero();

            // 删除不存在的资源 -> 404
            mvc.perform(delete("/api/admin/resources/" + idA)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNotFound());
        } finally {
            resourceMapper.deleteById(idA);
            resourceMapper.deleteById(idB);
        }
    }

    private long createResource(Map<String, Object> body) throws Exception {
        String resp = mvc.perform(post("/api/admin/resources")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long id = json.readTree(resp).path("data").path("id").asLong();
        assertThat(id).isPositive();
        return id;
    }

    @Test
    @DisplayName("管理端聊天消息分页筛选与逻辑删除")
    void adminChatMessagesFilterAndDelete() throws Exception {
        long uid = System.nanoTime();
        long id1 = postChat("Z2-JFL", "管理端筛选消息一-" + uid);
        long id2 = postChat("Z2-JFL", "管理端筛选消息二-" + uid);
        try {
            JsonNode page = getJson("/api/admin/chat-messages", adminToken,
                    "hospitalCode", "Z2-JFL", "keyword", String.valueOf(uid),
                    "page", 1, "size", 1);
            assertThat(page.path("total").asLong()).isEqualTo(2);
            assertThat(page.path("records").size()).isEqualTo(1);
            // 默认按 id 倒序，第一条是最新消息
            assertThat(page.path("records").get(0).path("id").asLong()).isEqualTo(id2);
            assertThat(page.path("records").get(0).path("senderName").asText()).isEqualTo("demo");

            JsonNode page2 = getJson("/api/admin/chat-messages", adminToken,
                    "keyword", String.valueOf(uid), "page", 2, "size", 1);
            assertThat(page2.path("records").get(0).path("id").asLong()).isEqualTo(id1);

            mvc.perform(delete("/api/admin/chat-messages/" + id2)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            JsonNode afterDelete = getJson("/api/admin/chat-messages", adminToken,
                    "keyword", String.valueOf(uid));
            assertThat(afterDelete.path("total").asLong()).isEqualTo(1);

            // 删除不存在的消息 -> 404
            mvc.perform(delete("/api/admin/chat-messages/" + id2)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNotFound());
        } finally {
            ChatRoomMessage m1 = chatMessageMapper.selectById(id1);
            ChatRoomMessage m2 = chatMessageMapper.selectById(id2);
            if (m1 != null) chatMessageMapper.deleteById(id1);
            if (m2 != null) chatMessageMapper.deleteById(id2);
        }
    }

    private long postChat(String hospitalCode, String content) throws Exception {
        String resp = mvc.perform(post("/api/services/chat-messages")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "hospitalCode", hospitalCode,
                                "content", content))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long id = json.readTree(resp).path("data").path("id").asLong();
        assertThat(id).isPositive();
        return id;
    }

    @Test
    @DisplayName("患者访问管理端资源与聊天室接口返回 403，未登录返回 401")
    void adminEndpointsRequireAdmin() throws Exception {
        mvc.perform(get("/api/admin/resources"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/chat-messages"))
                .andExpect(status().isUnauthorized());

        MvcResult r1 = mvc.perform(get("/api/admin/resources")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden())
                .andReturn();
        assertThat(json.readTree(r1.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("code").asInt()).isEqualTo(40300);

        mvc.perform(get("/api/admin/chat-messages")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/chat-messages/1")
                        .header("Authorization", "Bearer " + patientToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/resources")
                        .header("Authorization", "Bearer " + patientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hospitalCode\":\"Z2-JFL\",\"title\":\"x\",\"resourceType\":\"GUIDE\"}"))
                .andExpect(status().isForbidden());
    }
}
