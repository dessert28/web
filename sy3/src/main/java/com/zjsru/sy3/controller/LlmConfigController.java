package com.zjsru.sy3.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * AI 模型设置页面控制器。
 */
@Controller
public class LlmConfigController {

    @GetMapping("/ai-settings")
    public String page() {
        return "ai-settings";
    }
}
