package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.DoctorWorkbenchResult;
import com.zjsru.sy3.domain.Result;
import com.zjsru.sy3.service.AppointmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 医生工作台 JSON 查询接口。
 */
@RestController
@RequestMapping("/api/doctor")
@RequiredArgsConstructor
public class DoctorWorkbenchApiController {

    private final AppointmentService appointmentService;

    @GetMapping("/appointments")
    public Result<DoctorWorkbenchResult> appointments(Authentication authentication,
                                                      @RequestParam(value = "date", required = false) String date,
                                                      @RequestParam(value = "status", required = false) String status,
                                                      @RequestParam(value = "patientName", required = false) String patientName) {
        DoctorWorkbenchResult result = appointmentService.queryDoctorAppointments(
                authentication.getName(), date, status, patientName);
        return Result.success(result);
    }
}
