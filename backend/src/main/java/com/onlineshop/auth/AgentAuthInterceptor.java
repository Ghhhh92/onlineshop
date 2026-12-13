package com.onlineshop.auth;

import com.onlineshop.service.AgentAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 对智能体接口统一校验 Authorization 和 API-Version。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
@Component
@RequiredArgsConstructor
public class AgentAuthInterceptor implements HandlerInterceptor {

    private final AgentAuthService agentAuthService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        agentAuthService.validate(request.getHeader("Authorization"), request.getHeader("API-Version"));
        return true;
    }
}
