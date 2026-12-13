package com.onlineshop.service;

import com.onlineshop.common.AgentErrors;
import com.onlineshop.config.ShopProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 智能体接口鉴权：校验 Bearer token 和课程统一协议版本。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
@Service
@RequiredArgsConstructor
public class AgentAuthService {

    public static final String PROTOCOL_VERSION = "2026-11-19";

    private final ShopProperties properties;

    public void validate(String authorization, String apiVersion) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw AgentErrors.unauthorized();
        }
        String token = authorization.substring(7).trim();
        if (token.isEmpty() || !constantTimeEquals(properties.agent().apiKey(), token)) {
            throw AgentErrors.unauthorized();
        }
        if (!PROTOCOL_VERSION.equals(apiVersion)) {
            throw AgentErrors.invalidParams("$.headers.API-Version", "API-Version 必须为 " + PROTOCOL_VERSION);
        }
    }

    private boolean constantTimeEquals(String expected, String actual) {
        if (expected == null) {
            return false;
        }
        return java.security.MessageDigest.isEqual(
                expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                actual.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
