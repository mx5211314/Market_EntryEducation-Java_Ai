package com.investedu.smartassistant.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> status(ResponseStatusException error) {
        return response(error.getStatusCode().value(), error.getReason() == null ? "请求未能完成" : error.getReason());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> invalid(IllegalArgumentException error) {
        return response(400, error.getMessage() == null ? "请求参数不正确" : error.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> unreadable() { return response(400, "请求内容格式不正确"); }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Map<String, Object>> duplicate() { return response(409, "记录已存在，请检查后重试"); }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> denied() { return response(403, "没有权限执行此操作"); }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> notFound() { return response(404, "页面或资源不存在"); }

    @ExceptionHandler({org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, Object>> parameters() { return response(400, "请求参数不正确"); }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> method() { return response(405, "此接口不支持该请求方式"); }

    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> media() { return response(415, "不支持此请求格式"); }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> unexpected(Exception error) {
        String errorId = UUID.randomUUID().toString().substring(0, 12);
        log.error("请求处理失败，编号 {}，异常类型 {}", errorId, error.getClass().getName());
        return ResponseEntity.internalServerError().body(Map.of("code", 500, "message", "服务暂时不可用，请稍后重试", "errorId", errorId));
    }

    private ResponseEntity<Map<String, Object>> response(int code, String message) {
        return ResponseEntity.status(code).body(Map.of("code", code, "message", message));
    }
}
