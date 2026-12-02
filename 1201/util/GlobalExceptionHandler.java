package com.zjsru.util;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    // 处理空指针异常
    @ExceptionHandler(NullPointerException.class)//字面量
    public String nullPointerExceptionHandler(NullPointerException e) {
        e.printStackTrace();
        return "空指针异常"+e.getMessage();
        //return Result.fail("空指针异常"+e.getMessage());
    }
    //2.处理算术异常
    @ExceptionHandler(ArithmeticException.class)
    public Result<String> arithmeticExceptionHandler(ArithmeticException e) {
        e.printStackTrace();
        return Result.fail("算术异常"+e.getMessage());
    }
    //3.处理其他异常
    @ExceptionHandler(Exception.class)
    public Result<String> exceptionHandler(Exception e) {
        e.printStackTrace();
        return Result.fail("其他异常"+e.getMessage());
    }

    //4.静态资源找不到（浏览器自动请求 favicon.ico、图片路径写错等）
    //   这是正常的 404，不该被上面的 Exception 处理器兜成"其他异常"并返回 200
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Void> noResourceFoundHandler(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }

}
