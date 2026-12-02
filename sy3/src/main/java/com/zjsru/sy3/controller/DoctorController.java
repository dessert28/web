package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.Doctor;
import com.zjsru.sy3.domain.Schedule;
import com.zjsru.sy3.service.DoctorService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/**
 * 医生详情与未来出诊排班控制器。
 */
@Controller
@RequiredArgsConstructor
public class DoctorController {

    private final DoctorService doctorService;

    @GetMapping("/doctor/{id}")
    public String detail(@PathVariable("id") Integer id, Model model) {
        Doctor doctor = doctorService.getDoctorDetail(id);
        List<Schedule> schedules = doctorService.listFutureSchedules(id);

        model.addAttribute("doctor", doctor);
        model.addAttribute("schedules", schedules);
        return "doctorDetail";
    }
}
