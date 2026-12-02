package com.zjsru.sy3.exception;

import com.zjsru.sy3.domain.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * API 全局异常处理：仅拦截 @RestController，统一返回 Result{code:500, msg, data:null}，
 * 绝不向前端暴露 SQLException 或堆栈原文。
 */
@Slf4j
@Order(1)
@RestControllerAdvice(annotations = RestController.class)
public class GlobalApiExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public Result<Void> handleBusiness(BusinessException ex, HttpServletRequest req) {
        log.warn("API 业务校验失败 user={} uri={} msg={}", currentUser(), req.getRequestURI(), ex.getMessage());
        return Result.fail(ex.getMessage());
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public Result<Void> handleDuplicateKey(DuplicateKeyException ex, HttpServletRequest req) {
        log.warn("API 唯一键冲突 user={} uri={}", currentUser(), req.getRequestURI(), ex);
        return Result.fail("您已预约该医生该时段，请勿重复提交");
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class, HttpMessageNotReadableException.class})
    public Result<Void> handleBadRequest(Exception ex, HttpServletRequest req) {
        log.warn("API 参数格式错误 user={} uri={} msg={}", currentUser(), req.getRequestURI(), ex.getMessage());
        return Result.fail("请求参数格式不正确，请检查输入");
    }

    @ExceptionHandler(DataAccessException.class)
    public Result<Void> handleDataAccess(DataAccessException ex, HttpServletRequest req) {
        log.error("API 数据库访问异常 user={} uri={}", currentUser(), req.getRequestURI(), ex);
        return Result.fail("数据服务暂时不可用，请稍后重试");
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> handleUnknown(Exception ex, HttpServletRequest req) {
        log.error("API 未预期异常 user={} uri={}", currentUser(), req.getRequestURI(), ex);
        return Result.fail("系统繁忙，请稍后重试");
    }

    private String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "anonymous" : auth.getName();
    }
}
