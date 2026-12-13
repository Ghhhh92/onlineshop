package com.onlineshop.dto;

import java.util.List;

/**
 * 商品 feed 分页响应。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
public record AgentFeedResponse(int page, int size, long total, List<AgentFeedItem> products) {
}
