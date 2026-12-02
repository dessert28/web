package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.Department;
import com.zjsru.sy3.service.DepartmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 科室首页、登录页与错误页控制器。
 */
@Controller
@RequiredArgsConstructor
public class HomeController {

    private final DepartmentService departmentService;

    @GetMapping({"/", "/index"})
    public String index(@RequestParam(value = "keyword", required = false) String keyword, Model model) {
        List<Department> departments = departmentService.listDepartments(keyword);
        model.addAttribute("departments", departments);
        model.addAttribute("keyword", keyword == null ? "" : keyword.trim());
        return "index";
    }

    @GetMapping("/login")
    public String login(@RequestParam(value = "error", required = false) String error,
                        @RequestParam(value = "logout", required = false) String logout,
                        Model model) {
        if (error != null) {
            model.addAttribute("loginError", "用户名或密码错误，请重试");
        }
        if (logout != null) {
            model.addAttribute("logoutMsg", "您已安全退出登录");
        }
        return "login";
    }

    @GetMapping("/error/403")
    public String forbidden(Model model) {
        model.addAttribute("errorMessage", "当前账号权限不足，无法访问该页面或执行此操作");
        return "error/403";
    }
}
