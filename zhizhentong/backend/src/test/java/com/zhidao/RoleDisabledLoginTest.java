package com.zhidao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 角色停用后登录拦截测试。
 *
 * <p>管理员在 /admin/roles 停用某个角色后，该角色账号不能再登录；
 * 测试带 {@code @Transactional}，结束自动回滚角色状态，不影响其他用例。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@DisplayName("角色管理：停用角色后登录被拒")
class RoleDisabledLoginTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Test
    @DisplayName("停用 DOCTOR 角色后，医生账号登录返回 401")
    void disabledRoleCannotLogin() throws Exception {
        String adminToken = login("admin", "demo1234", true);

        // 种子角色 id=2 是 DOCTOR；PUT 需要完整 RoleRequest（code 仅作格式校验）
        String updateBody = json.writeValueAsString(Map.of(
                "code", "DOCTOR",
                "name", "医生",
                "description", "医生工作台",
                "permissions", "doctor:patients,doctor:record,doctor:consult,doctor:ai,doctor:brief",
                "enabled", false));
        mvc.perform(put("/api/admin/roles/2")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk());

        MvcResult denied = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "username", "doctor",
                                "password", "demo1234"))))
                .andExpect(status().isUnauthorized())
                .andReturn();
        JsonNode body = json.readTree(denied.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.path("code").asInt()).isEqualTo(40101);
    }

    private String login(String username, String password, boolean expectOk) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "username", username,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        String token = json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("token").asText();
        assertThat(token).isNotBlank();
        return token;
    }
}
