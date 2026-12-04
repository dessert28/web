package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.Department;
import com.zjsru.sy3.service.DepartmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 智能预问诊页面控制器。
 */
@Controller
@RequiredArgsConstructor
public class AiConsultController {

    private final DepartmentService departmentService;

    @GetMapping("/ai-consult")
    public String page(Model model) {
        model.addAttribute("pageTitle", "智能预问诊助手");
        model.addAttribute("tip", "输入症状描述，例如：最近三天头痛、发烧 38.5℃，该看什么科？");
        model.addAttribute("apiUrl", "/api/public/ai/consult");
        model.addAttribute("emptyTip", "还没有对话，请在下方输入症状开始咨询……");
        // 仅下发服务端已有的科室白名单，供前端把 AI 回答中的科室名渲染成可点击链接
        model.addAttribute("deptLinks", buildDepartmentLinks());
        return "ai-consult";
    }

    private Map<String, Integer> buildDepartmentLinks() {
        Map<String, Integer> links = new LinkedHashMap<>();
        for (Department dept : departmentService.listDepartments(null)) {
            links.put(dept.getDeptName(), dept.getId());
        }
        // AI 常用说法映射到已有科室；库里不存在的前缀（如「急诊科」）不生成链接
        addAlias(links, "神经内科", "神经科");
        addAlias(links, "呼吸内科", "内科");
        addAlias(links, "消化内科", "内科");
        addAlias(links, "内分泌科", "内科");
        addAlias(links, "普外科", "外科");
        return links;
    }

    private void addAlias(Map<String, Integer> links, String alias, String canonical) {
        Integer id = links.get(canonical);
        if (id != null) {
            links.put(alias, id);
        }
    }
}
