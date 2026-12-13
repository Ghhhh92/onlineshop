package com.onlineshop.controller;

import com.onlineshop.auth.CustomerSession;
import com.onlineshop.auth.RequireCustomerLogin;
import com.onlineshop.common.Result;
import com.onlineshop.dto.ClaimRequest;
import com.onlineshop.dto.ClaimSummary;
import com.onlineshop.service.OrderClaimService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 订单认领页接口：GET 公开只读，POST 需要客户登录。
 */
@RestController
@RequestMapping("/api/claim")
@RequiredArgsConstructor
public class ClaimController {

    private final OrderClaimService claims;

    @GetMapping("/{token}")
    public Result<ClaimSummary> view(@PathVariable String token, HttpSession session) {
        return Result.success(claims.summary(token, CustomerSession.currentCustomerId(session)));
    }

    @RequireCustomerLogin
    @PostMapping("/{token}")
    public Result<ClaimSummary> claim(@PathVariable String token,
                                      @RequestBody(required = false) ClaimRequest request,
                                      HttpSession session) {
        return Result.success(claims.claim(token, CustomerSession.currentCustomerId(session),
                request == null ? null : request.phoneLast4()));
    }
}
