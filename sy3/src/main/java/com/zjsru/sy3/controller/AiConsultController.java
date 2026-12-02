package com.zjsru.sy3.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 智能预问诊页面控制器。
 */
@Controller
public class AiConsultController {

    @GetMapping("/ai-consult")
    public String page(Model model) {
        model.addAttribute("pageTitle", "智能预问诊助手");
        model.addAttribute("tip", "输入症状描述，例如：最近三天头痛、发烧 38.5℃，该看什么科？");
        model.addAttribute("apiUrl", "/api/public/ai/consult");
        model.addAttribute("emptyTip", "还没有对话，请在下方输入症状开始咨询……");
        return "ai-consult";
    }
}
