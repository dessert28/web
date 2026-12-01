package com.zjsru.controller;

import com.zjsru.domain.Result;
import com.zjsru.service.AiConsultService;
import com.zjsru.service.ChatTurn;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.List;

/**
 * 智能预问诊：页面 + POST/GET 接口。
 *
 * <p>类上是 {@code @Controller}（页面方法走视图解析），接口方法单独加
 * {@code @ResponseBody}；不要在类上加 {@code @RequestMapping("/api/public/ai")}，
 * 否则页面路径 /ai-consult 也会被加上前缀。</p>
 */
@Controller
public class AiConsultController {

    private final AiConsultService aiConsultService;

    public AiConsultController(AiConsultService aiConsultService) {
        this.aiConsultService = aiConsultService;
    }

    @GetMapping("/ai-consult")
    public String page(Model model) {
        model.addAttribute("pageTitle", "智能预问诊助手");
        model.addAttribute("tip", "输入症状描述，例如：最近三天头痛、发烧 38.5℃，该看什么科？");
        model.addAttribute("apiUrl", "/api/public/ai/consult");
        model.addAttribute("emptyTip", "还没有对话，请在下方输入症状开始咨询……");
        return "ai-consult";
    }

    /** Jackson 按 record 字段名反序列化；旧客户端不传 history 时为 null，服务层已判空。 */
    public record ConsultRequest(String symptom, List<ChatTurn> history) {
    }

    @PostMapping("/api/public/ai/consult")
    @ResponseBody
    public Result<String> consult(@RequestBody ConsultRequest request) {
        return doConsult(request.symptom(), request.history());
    }

    /** 课堂演示：地址栏直接打开；GET 固定走单轮，不带历史。 */
    @GetMapping("/api/public/ai/consult")
    @ResponseBody
    public Result<String> consultGet(@RequestParam String symptom) {
        return doConsult(symptom, List.of());
    }

    private Result<String> doConsult(String symptom, List<ChatTurn> history) {
        if (symptom == null || symptom.isBlank()) {
            return Result.fail("症状描述不能为空");
        }
        return Result.success(aiConsultService.consult(symptom, history));
    }

    /**
     * 本控制器的兜底出口：模型调用失败时也返回 Result{code,msg,data}，
     * 避免把 Spring Boot 默认错误结构漏给前端（那样前端只能读到 undefined）。
     */
    @ExceptionHandler(Exception.class)
    @ResponseBody
    public Result<String> onError(Exception e) {
        return Result.fail("AI 服务调用失败：" + e.getMessage());
    }
}
