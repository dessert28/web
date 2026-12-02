package com.zjsru.sy3.controller;

import com.zjsru.sy3.domain.Result;
import com.zjsru.sy3.exception.BusinessException;
import com.zjsru.sy3.service.AiConsultService;
import com.zjsru.sy3.service.ChatTurn;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 智能预问诊 REST 接口（统一由 GlobalApiExceptionHandler 兜底返回 Result）。
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class AiConsultApiController {

    private final AiConsultService aiConsultService;

    public record ConsultRequest(String symptom, List<ChatTurn> history) {
    }

    @PostMapping("/api/public/ai/consult")
    public Result<String> consult(Authentication authentication, @RequestBody ConsultRequest request) {
        String user = authentication == null ? "anonymous" : authentication.getName();
        String symptom = request == null ? null : request.symptom();
        List<ChatTurn> history = request == null ? null : request.history();
        if (symptom == null || symptom.isBlank()) {
            throw new BusinessException("症状描述不能为空");
        }
        try {
            String answer = aiConsultService.consult(symptom, history);
            return Result.success(answer);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("AI 问诊调用失败 user={} historySize={} type={}",
                    user, history == null ? 0 : history.size(), e.getClass().getSimpleName());
            throw new BusinessException("AI 服务调用失败：" + e.getMessage());
        }
    }
}
