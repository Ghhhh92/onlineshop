package com.onlineshop.common;

import com.onlineshop.controller.AgentApi;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 智能体接口异常处理：成功响应沿用各资源结构，失败统一返回 ACP 错误对象。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = AgentApi.class)
public class AgentExceptionHandler {

    @ExceptionHandler(AgentException.class)
    public ResponseEntity<Map<String, Object>> handleAgent(AgentException e) {
        return error(e.getStatus(), e.getType(), e.getCode(), e.getMessage(), e.getParam(), e.getDetails());
    }

    @ExceptionHandler(BizException.class)
    public ResponseEntity<Map<String, Object>> handleBiz(BizException e) {
        HttpStatus status = HttpStatus.resolve(e.getCode());
        if (status == null || !status.isError()) {
            status = HttpStatus.BAD_REQUEST;
        }
        if (e.getMessage() != null && e.getMessage().contains("库存不足")) {
            return error(HttpStatus.CONFLICT, AgentErrors.TYPE_INVALID_REQUEST,
                    "STOCK_NOT_ENOUGH", e.getMessage(), "$.line_items[0].quantity");
        }
        if (e.getMessage() != null && e.getMessage().contains("商品不存在")) {
            return error(HttpStatus.NOT_FOUND, AgentErrors.TYPE_INVALID_REQUEST,
                    "PRODUCT_NOT_FOUND", e.getMessage(), "$.line_items[0].id");
        }
        String code = status == HttpStatus.NOT_FOUND ? "RESOURCE_NOT_FOUND" : "INVALID_PARAMS";
        return error(status, AgentErrors.TYPE_INVALID_REQUEST, code, e.getMessage(), null);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<Map<String, Object>> handleBind(BindException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError != null ? fieldError.getDefaultMessage() : "参数校验失败";
        String param = fieldError != null ? protocolField(fieldError.getField()) : null;
        return error(HttpStatus.BAD_REQUEST, AgentErrors.TYPE_INVALID_REQUEST,
                "INVALID_PARAMS", message, param);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleNotReadable(HttpMessageNotReadableException e) {
        return error(HttpStatus.BAD_REQUEST, AgentErrors.TYPE_INVALID_REQUEST,
                "INVALID_PARAMS", "请求体格式不正确", "body");
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, Object>> handleParameter(Exception e) {
        String param = "param";
        if (e instanceof MissingServletRequestParameterException missing) {
            param = "$." + missing.getParameterName();
        } else if (e instanceof MethodArgumentTypeMismatchException mismatch) {
            param = "$." + mismatch.getName();
        }
        return error(HttpStatus.BAD_REQUEST, AgentErrors.TYPE_INVALID_REQUEST,
                "INVALID_PARAMS", "请求参数格式不正确", param);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMethod(HttpRequestMethodNotSupportedException e) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, AgentErrors.TYPE_INVALID_REQUEST,
                "METHOD_NOT_ALLOWED", "不支持该请求方法", null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception e) {
        log.error("智能体接口异常", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, AgentErrors.TYPE_PROCESSING_ERROR,
                "INTERNAL_ERROR", "服务器内部错误", null);
    }

    private static String protocolField(String field) {
        if (field == null) {
            return null;
        }
        return field.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase();
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String type,
                                                             String code, String message, String param) {
        return error(status, type, code, message, param, Map.of());
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String type,
                                                             String code, String message, String param,
                                                             Map<String, Object> details) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", type);
        body.put("code", code);
        body.put("message", message);
        body.put("param", param);
        if (details != null && !details.isEmpty()) {
            body.putAll(details);
        }
        return ResponseEntity.status(status).body(body);
    }
}
