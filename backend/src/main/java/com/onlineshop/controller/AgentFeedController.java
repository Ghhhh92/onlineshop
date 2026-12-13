package com.onlineshop.controller;

import com.onlineshop.common.AgentErrors;
import com.onlineshop.dto.AgentFeedResponse;
import com.onlineshop.service.AgentFeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agent+ 商品 feed。鉴权和版本头由统一拦截器校验。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentFeedController implements AgentApi {

    private final AgentFeedService agentFeedService;

    @GetMapping("/feed")
    public AgentFeedResponse feed(@RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        int pageNo = page == null ? 1 : page;
        int pageSize = size == null ? 50 : size;
        if (pageNo < 1) {
            throw AgentErrors.invalidParams("$.page", "page 必须从 1 开始");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw AgentErrors.invalidParams("$.size", "size 需在 1～100 之间");
        }
        return agentFeedService.feed(pageNo, pageSize);
    }
}
