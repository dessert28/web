package com.zjsru.sy3;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityAccessTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void anonymousCanVisitHomeButRedirectedOnProtectedPages() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/department/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        mockMvc.perform(get("/doctor/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        // 默认 demo-mode=false 时，问诊页同样受保护
        mockMvc.perform(get("/ai-consult"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void loginRedirectsBackToSavedDepartmentRequest() throws Exception {
        MvcResult unauth = mockMvc.perform(get("/department/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) unauth.getRequest().getSession(false);

        mockMvc.perform(post("/login")
                        .session(session)
                        .with(csrf())
                        .param("username", "patient")
                        .param("password", "1234"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/department/1*"));
    }

    @Test
    void csrfIsEnforcedOnLoginAndApiPost() throws Exception {
        mockMvc.perform(post("/login")
                        .param("username", "patient")
                        .param("password", "1234"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "patient", roles = "PATIENT")
    void patientCannotAccessDoctorWorkbenchAndNeedsCsrfForPost() throws Exception {
        mockMvc.perform(get("/doctor/workbench"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/appointment/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"doctorId\":1,\"visitDate\":\"2099-01-01\",\"slot\":\"AM\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "doctor", roles = "DOCTOR")
    void doctorCannotAccessPatientBookingRoutes() throws Exception {
        mockMvc.perform(get("/appointment/my"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/appointment/create")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"doctorId\":1,\"visitDate\":\"2099-01-01\",\"slot\":\"AM\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(500));
    }
}
