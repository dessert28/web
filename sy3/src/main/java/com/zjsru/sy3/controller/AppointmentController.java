package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.AppointmentVO;
import com.zjsru.sy3.domain.Doctor;
import com.zjsru.sy3.domain.Schedule;
import com.zjsru.sy3.service.AppointmentService;
import com.zjsru.sy3.service.DoctorService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 患者预约提交页与我的预约页控制器。
 */
@Controller
@RequiredArgsConstructor
public class AppointmentController {

    private final DoctorService doctorService;
    private final AppointmentService appointmentService;

    @GetMapping("/appointment/create")
    public String createPage(@RequestParam(value = "doctorId") Integer doctorId,
                             @RequestParam(value = "scheduleId", required = false) Long scheduleId,
                             @RequestParam(value = "visitDate", required = false) String visitDate,
                             @RequestParam(value = "slot", required = false) String slot,
                             Model model) {
        Doctor doctor = doctorService.getDoctorDetail(doctorId);
        List<Schedule> schedules = doctorService.listFutureSchedules(doctorId);

        Schedule selected = null;
        if (scheduleId != null) {
            selected = doctorService.getScheduleById(scheduleId);
        }
        String initDate = selected != null ? selected.getVisitDate().toString() : (visitDate == null ? "" : visitDate);
        String initSlot = selected != null ? selected.getSlot() : (slot == null ? "AM" : slot);

        model.addAttribute("doctor", doctor);
        model.addAttribute("schedules", schedules);
        model.addAttribute("initDate", initDate);
        model.addAttribute("initSlot", initSlot);
        return "appointmentCreate";
    }

    @GetMapping("/appointment/my")
    public String myAppointmentsPage(Authentication authentication, Model model) {
        List<AppointmentVO> appointments = appointmentService.listMyAppointments(authentication.getName());
        model.addAttribute("appointments", appointments);
        return "myAppointments";
    }
}
