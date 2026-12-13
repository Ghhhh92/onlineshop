package com.onlineshop.common;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * 智能体接口业务异常，携带协议要求的错误码和出错字段。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
public class AgentException extends RuntimeException {

    private final HttpStatus status;
    private final String type;
    private final String code;
    private final String param;
    private final Map<String, Object> details;

    public AgentException(HttpStatus status, String type, String code, String message, String param) {
        this(status, type, code, message, param, Map.of());
    }

    public AgentException(HttpStatus status, String type, String code, String message, String param,
                          Map<String, Object> details) {
        super(message);
        this.status = status;
        this.type = type;
        this.code = code;
        this.param = param;
        this.details = details == null ? Map.of() : Map.copyOf(details);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getType() {
        return type;
    }

    public String getCode() {
        return code;
    }

    public String getParam() {
        return param;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}
