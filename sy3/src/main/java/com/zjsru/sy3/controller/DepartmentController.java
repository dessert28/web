package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.Department;
import com.zjsru.sy3.domain.Doctor;
import com.zjsru.sy3.service.DepartmentService;
import com.zjsru.sy3.service.DoctorService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 科室详情与医生列表控制器。
 */
@Controller
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;
    private final DoctorService doctorService;

    @GetMapping("/department/{id}")
    public String detail(@PathVariable("id") Integer id,
                         @RequestParam(value = "sort", defaultValue = "title") String sort,
                         Model model) {
        Department department = departmentService.getDepartmentById(id);
        String activeSort = "remaining".equalsIgnoreCase(sort) ? "remaining" : "title";
        List<Doctor> doctors = doctorService.listByDepartment(id, activeSort);

        model.addAttribute("department", department);
        model.addAttribute("doctors", doctors);
        model.addAttribute("activeSort", activeSort);
        return "departmentDetail";
    }
}
