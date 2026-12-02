package com.zjsru.sy3.exception;

import com.zjsru.sy3.controller.NavigationAdvice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 页面全局异常处理：将资源不存在或路径参数非法转为友好 404 页面，避免 500 白屏。
 */
@Slf4j
@Order(2)
@ControllerAdvice(annotations = Controller.class)
@RequiredArgsConstructor
public class GlobalPageExceptionHandler {

    private final NavigationAdvice navigationAdvice;

    @ExceptionHandler({ResourceNotFoundException.class, MethodArgumentTypeMismatchException.class})
    public String handleNotFound(Exception ex, HttpServletRequest req, HttpServletResponse resp, Model model) {
        log.warn("页面资源不存在或参数无效 uri={} msg={}", req.getRequestURI(), ex.getMessage());
        resp.setStatus(HttpStatus.NOT_FOUND.value());
        populateNav(model);
        model.addAttribute("errorMessage", ex instanceof ResourceNotFoundException
                ? ex.getMessage()
                : "请求的路径参数格式不正确");
        return "error/404";
    }

    @ExceptionHandler(Exception.class)
    public String handlePageError(Exception ex, HttpServletRequest req, HttpServletResponse resp, Model model) {
        log.error("页面渲染异常 uri={}", req.getRequestURI(), ex);
        resp.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
        populateNav(model);
        model.addAttribute("errorMessage", "页面处理失败，请返回首页重试");
        return "error/500";
    }

    private void populateNav(Model model) {
        model.addAttribute("navUsername", navigationAdvice.navUsername());
        model.addAttribute("navRole", navigationAdvice.navRole());
        model.addAttribute("aiDemoMode", navigationAdvice.aiDemoMode());
    }
}
