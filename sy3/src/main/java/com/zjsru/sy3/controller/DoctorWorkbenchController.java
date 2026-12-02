package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.DoctorWorkbenchResult;
import com.zjsru.sy3.service.AppointmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 医生工作台页面控制器：严格从登录身份取医生编号，禁止从请求参数接收 doctorId。
 */
@Controller
@RequiredArgsConstructor
public class DoctorWorkbenchController {

    private final AppointmentService appointmentService;

    @GetMapping("/doctor/workbench")
    public String workbench(Authentication authentication,
                            @RequestParam(value = "date", required = false) String date,
                            @RequestParam(value = "status", required = false) String status,
                            @RequestParam(value = "patientName", required = false) String patientName,
                            Model model) {
        DoctorWorkbenchResult result = appointmentService.queryDoctorAppointments(
                authentication.getName(), date, status, patientName);
        model.addAttribute("workbench", result);
        return "doctorWorkbench";
    }
}
