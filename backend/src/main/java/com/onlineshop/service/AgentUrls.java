package com.onlineshop.service;

import com.onlineshop.config.ShopProperties;
import org.springframework.stereotype.Component;

/**
 * 生成智能体响应中的公网绝对地址。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
@Component
public class AgentUrls {

    private final String baseUrl;

    public AgentUrls(ShopProperties properties) {
        String configured = properties.agent().publicBaseUrl();
        this.baseUrl = configured == null || configured.isBlank()
                ? "http://localhost:8000"
                : configured.replaceAll("/+$", "");
    }

    public String base() {
        return baseUrl;
    }

    public String absolute(String pathOrUrl) {
        if (pathOrUrl == null || pathOrUrl.isBlank()) {
            return null;
        }
        if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            return pathOrUrl;
        }
        return pathOrUrl.startsWith("/") ? baseUrl + pathOrUrl : baseUrl + "/" + pathOrUrl;
    }
}
