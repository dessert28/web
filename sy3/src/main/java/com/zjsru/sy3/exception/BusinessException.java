package com.zjsru.sy3.exception;

/**
 * 可直接展示给前端用户的业务异常。
 */
public class BusinessException extends RuntimeException {
    public BusinessException(String message) {
        super(message);
    }
}
