package com.onlineshop.common;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * 智能体接口的 ACP 错误对象：{ type, code, message, param }。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
public final class AgentErrors {

    public static final String TYPE_INVALID_REQUEST = "invalid_request";
    public static final String TYPE_REQUEST_NOT_IDEMPOTENT = "request_not_idempotent";
    public static final String TYPE_PROCESSING_ERROR = "processing_error";

    private AgentErrors() {
    }

    public static AgentException exception(HttpStatus status, String type, String code,
                                           String message, String param) {
        return new AgentException(status, type, code, message, param);
    }

    public static AgentException unauthorized() {
        return exception(HttpStatus.UNAUTHORIZED, TYPE_INVALID_REQUEST,
                "UNAUTHORIZED", "鉴权失败", "Authorization");
    }

    public static AgentException invalidParams(String param, String message) {
        return exception(HttpStatus.BAD_REQUEST, TYPE_INVALID_REQUEST,
                "INVALID_PARAMS", message, param);
    }

    public static AgentException notFound(String code, String message, String param) {
        return exception(HttpStatus.NOT_FOUND, TYPE_INVALID_REQUEST, code, message, param);
    }

    public static AgentException conflict(String code, String type, String message, String param) {
        return exception(HttpStatus.CONFLICT, type, code, message, param);
    }

    /**
     * 幂等/重复完成时把原订单对象一起返回。
     */
    public static AgentException conflictWithOrder(String code, String message, String param,
                                                   Map<String, Object> order) {
        return new AgentException(HttpStatus.CONFLICT, TYPE_REQUEST_NOT_IDEMPOTENT,
                code, message, param, Map.of("order", order));
    }

    public static AgentException methodNotAllowed(String message) {
        return exception(HttpStatus.METHOD_NOT_ALLOWED, TYPE_INVALID_REQUEST,
                "METHOD_NOT_ALLOWED", message, null);
    }

    public static AgentException internalError() {
        return exception(HttpStatus.INTERNAL_SERVER_ERROR, TYPE_PROCESSING_ERROR,
                "INTERNAL_ERROR", "服务器内部错误", null);
    }
}
