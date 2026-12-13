package com.onlineshop.dto;

import com.onlineshop.service.AgentCatalogService;

/**
 * 购物车或结算会话中持久化的商品行快照。金额单位为分。
 */
public record AgentStoredLine(Long productId, String id, String sku, String name, int quantity,
                              long unitAmount, long lineTotal) {

    public static AgentStoredLine from(AgentCatalogService.ResolvedLine line) {
        return new AgentStoredLine(line.productId(), line.id(), line.sku(), line.name(),
                line.quantity(), line.unitAmount(), line.lineTotal());
    }
}
