package com.zjsru.sy3.exception;

/**
 * 请求资源（科室、医生等）不存在时抛出的异常，由页面异常处理返回友好 404 页。
 */
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}
