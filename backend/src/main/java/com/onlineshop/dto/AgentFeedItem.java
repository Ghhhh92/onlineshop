package com.onlineshop.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * 商品 feed 中的一个可下单 SKU；价格和库存均为真实可售数据。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
public record AgentFeedItem(String id, String sku, String name, long price, int stock, String category,
                            String description, List<String> images, Map<String, Object> attributes,
                            @JsonProperty("created_at") String createdAt,
                            @JsonProperty("updated_at") String updatedAt) {
}
