package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.AppointmentCancelRequest;
import com.zjsru.sy3.domain.AppointmentCreateRequest;
import com.zjsru.sy3.domain.AppointmentVO;
import com.zjsru.sy3.domain.Result;
import com.zjsru.sy3.service.AppointmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 预约挂号 REST 接口（统一返回 Result）。
 */
@RestController
@RequestMapping("/api/appointment")
@RequiredArgsConstructor
public class AppointmentApiController {

    private final AppointmentService appointmentService;

    @PostMapping("/create")
    public Result<Map<String, Object>> create(Authentication authentication,
                                              @RequestBody AppointmentCreateRequest request) {
        Map<String, Object> data = appointmentService.createAppointment(authentication.getName(), request);
        return Result.success("预约成功", data);
    }

    @PostMapping("/cancel")
    public Result<Void> cancel(Authentication authentication,
                               @RequestBody AppointmentCancelRequest request) {
        Long id = request == null ? null : request.getAppointmentId();
        appointmentService.cancelAppointment(authentication.getName(), id);
        return Result.success("预约已取消，号源已回补", null);
    }

    @GetMapping("/my")
    public Result<List<AppointmentVO>> myList(Authentication authentication) {
        return Result.success(appointmentService.listMyAppointments(authentication.getName()));
    }
}
