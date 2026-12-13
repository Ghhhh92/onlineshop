package com.onlineshop.controller;

import com.onlineshop.service.AgentAuthService;
import com.onlineshop.service.AgentUrls;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * ACP 发现文档，供接入平台读取商城能力和入口。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
@RestController
@RequiredArgsConstructor
public class AgentDiscoveryController {

    private final AgentUrls urls;

    @GetMapping(value = "/.well-known/acp.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> discovery() {
        return Map.of(
                "name", "小组3·商城",
                "protocol", Map.of(
                        "name", "acp",
                        "supported_versions", List.of(AgentAuthService.PROTOCOL_VERSION)),
                "transports", List.of("rest"),
                "capabilities", Map.of("services", List.of("product_feed", "carts", "checkout")),
                "endpoints", Map.of(
                        "product_feed", urls.base() + "/api/agent/feed",
                        "carts", urls.base() + "/carts",
                        "checkout_sessions", urls.base() + "/checkout_sessions"));
    }
}
