package com.zjsru.sy3;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class Sy3ApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void homePageRendersDepartmentsAndSearchEmptyTip() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("心内科")));

        mockMvc.perform(get("/").param("keyword", "不存在的神秘科室XYZ"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("未找到与")));
    }

    @Test
    @WithMockUser(username = "patient", roles = "PATIENT")
    void aiConsultPageProvidesDepartmentLinkWhitelist() throws Exception {
        MvcResult result = mockMvc.perform(get("/ai-consult"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("DEPT_LINKS")))
                .andReturn();

        @SuppressWarnings("unchecked")
        Map<String, Integer> links = (Map<String, Integer>) result.getModelAndView().getModel().get("deptLinks");
        assertNotNull(links);
        // AI 常说的「神经内科」要映射到库里真实存在的「神经科」(id=5)
        assertEquals(5, links.get("神经内科"));
        assertEquals(1, links.get("心内科"));
        // 库里没有急诊科，不能生成指向不存在科室的链接
        assertFalse(links.containsKey("急诊科"));
    }

    @Test
    @WithMockUser(username = "patient", roles = "PATIENT")
    void missingDepartmentOrDoctorReturnsFriendly404Page() throws Exception {
        mockMvc.perform(get("/department/999999"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("未找到编号为 999999 的科室信息")));

        mockMvc.perform(get("/doctor/999999"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("未找到编号为 999999 的医生信息")));
    }
}
