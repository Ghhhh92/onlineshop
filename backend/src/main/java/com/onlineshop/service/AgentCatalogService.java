package com.onlineshop.service;

import com.onlineshop.common.AgentErrors;
import com.onlineshop.dto.AgentRequests;
import com.onlineshop.entity.Product;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.mapper.ProductMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把协议中的商品 id 解析为原商城商品，并合并重复行。
 */
@Service
@RequiredArgsConstructor
public class AgentCatalogService {

    private static final int MAX_QUANTITY = 999;

    private final ProductMapper productMapper;

    public List<ResolvedLine> resolve(List<AgentRequests.Line> requested) {
        if (requested == null || requested.isEmpty()) {
            throw AgentErrors.invalidParams("$.line_items", "至少需要一件商品");
        }
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        Map<Long, Product> products = new LinkedHashMap<>();
        for (AgentRequests.Line line : requested) {
            if (line == null || line.id() == null || line.id().isBlank()) {
                throw AgentErrors.invalidParams("$.line_items[0].id", "商品 id 不能为空");
            }
            if (line.quantity() == null || line.quantity() < 1 || line.quantity() > MAX_QUANTITY) {
                throw AgentErrors.invalidParams("$.line_items[0].quantity", "数量需在 1～999 之间");
            }
            Product product = find(line.id().trim());
            if (product == null) {
                throw AgentErrors.notFound("PRODUCT_NOT_FOUND",
                        "商品 " + line.id() + " 不存在", "$.line_items[0].id");
            }
            int merged = quantities.merge(product.getId(), line.quantity(), Integer::sum);
            if (merged > MAX_QUANTITY) {
                throw AgentErrors.invalidParams("$.line_items[0].quantity", "同一商品合计数量不能超过 999");
            }
            products.putIfAbsent(product.getId(), product);
        }
        List<ResolvedLine> lines = new ArrayList<>();
        quantities.forEach((productId, quantity) -> {
            Product product = products.get(productId);
            long unitAmount = product.getPrice().movePointRight(2).longValueExact();
            lines.add(new ResolvedLine(productId, AgentFeedService.productId(productId),
                    product.getSku(), product.getName(), quantity, unitAmount,
                    unitAmount * quantity, product.getStock(), product.getReservedStock(),
                    product.getStatus()));
        });
        return List.copyOf(lines);
    }

    public Product find(String id) {
        if (id.startsWith("P-")) {
            try {
                Long databaseId = Long.valueOf(id.substring(2));
                Product product = productMapper.selectById(databaseId);
                if (product != null) {
                    return product;
                }
            } catch (NumberFormatException ignored) {
                // 非数字的 P- 前缀继续按 SKU 查找，兼容商家自定义 SKU。
            }
        }
        return productMapper.selectBySku(id);
    }

    public void requirePurchasable(ResolvedLine line) {
        if (line.status() != ProductStatus.ON_SALE) {
            throw AgentErrors.notFound("PRODUCT_NOT_FOUND",
                    "商品「" + line.name() + "」不存在或已下架", "$.line_items[0].id");
        }
    }

    public void requireStock(ResolvedLine line, String param) {
        if (line.status() != ProductStatus.ON_SALE) {
            throw AgentErrors.notFound("PRODUCT_NOT_FOUND",
                    "商品「" + line.name() + "」不存在或已下架", "$.line_items[0].id");
        }
        int available = Math.max(0, line.stock() - line.reservedStock());
        if (available < line.quantity()) {
            throw AgentErrors.conflict("STOCK_NOT_ENOUGH", AgentErrors.TYPE_INVALID_REQUEST,
                    "商品 " + line.id() + " 库存不足，当前可售 " + available + " 件", param);
        }
    }

    /**
     * ACP 结算按 direct 口径校验 stock，不扣 reserved_stock。
     */
    public void requireDirectStock(ResolvedLine line, String param) {
        if (line.status() != ProductStatus.ON_SALE) {
            throw AgentErrors.notFound("PRODUCT_NOT_FOUND",
                    "商品「" + line.name() + "」不存在或已下架", "$.line_items[0].id");
        }
        int stock = Math.max(0, line.stock());
        if (stock < line.quantity()) {
            throw AgentErrors.conflict("STOCK_NOT_ENOUGH", AgentErrors.TYPE_INVALID_REQUEST,
                    "商品 " + line.id() + " 库存不足，当前可售 " + stock + " 件", param);
        }
    }

    public long total(List<ResolvedLine> lines) {
        return lines.stream().mapToLong(ResolvedLine::lineTotal).sum();
    }

    public record ResolvedLine(Long productId, String id, String sku, String name, int quantity,
                               long unitAmount, long lineTotal, int stock, int reservedStock,
                               ProductStatus status) {
        public BigDecimal priceYuan() {
            return BigDecimal.valueOf(unitAmount, 2);
        }
    }
}
