package com.onlineshop.service;

import com.onlineshop.dto.AgentRequests;
import com.onlineshop.dto.AgentStoredLine;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 构造协议示例中的购物车和结算响应结构，金额均为整数分。
 */
@Component
public class AgentCommerceViews {

    private final AgentUrls urls;
    private final OrderClaimService claims;

    public AgentCommerceViews(AgentUrls urls, OrderClaimService claims) {
        this.urls = urls;
        this.claims = claims;
    }

    public Map<String, Object> cart(String id, String status, List<AgentStoredLine> lines,
                                    AgentRequests.Buyer buyer, LocalDateTime expiresAt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", id);
        body.put("status", status);
        body.put("line_items", lines.stream().map(line -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", "li_" + line.productId());
            row.put("item", Map.of("id", line.id(), "name", line.name(),
                    "unit_amount", line.unitAmount()));
            row.put("quantity", line.quantity());
            row.put("totals", List.of(money("subtotal", line.lineTotal())));
            return row;
        }).toList());
        body.put("buyer", buyer);
        body.put("currency", "CNY");
        long total = total(lines);
        body.put("totals", List.of(money("subtotal", total), money("total", total)));
        body.put("continue_url", urls.base() + "/customer/orders");
        body.put("expires_at", AgentFeedService.utc(expiresAt));
        return body;
    }

    public Map<String, Object> checkout(String id, String status, List<AgentStoredLine> lines,
                                        AgentRequests.Buyer buyer, Long orderId, String orderNo,
                                        String checkoutSessionId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", id);
        body.put("status", status);
        body.put("buyer", buyer);
        body.put("currency", "CNY");
        body.put("line_items", lines.stream().map(line -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", line.id());
            row.put("name", line.name());
            row.put("quantity", line.quantity());
            row.put("unit_price", line.unitAmount());
            row.put("line_total", line.lineTotal());
            return row;
        }).toList());
        long total = total(lines);
        body.put("totals", List.of(labelAmount("subtotal", total), labelAmount("total", total)));
        List<Map<String, Object>> messages = new ArrayList<>();
        if (buyer == null || buyer.addressId() == null) {
            messages.add(Map.of("type", "info", "code", "ADDRESS_REQUIRED",
                    "message", orderId == null
                            ? "完成后需在 Web 商城补充或确认收货地址"
                            : "订单已生成，请买家在 Web 商城补充或确认收货地址"));
        }
        body.put("messages", messages);
        String base = urls.base() + "/checkout_sessions/" + id;
        List<Map<String, Object>> links = new ArrayList<>();
        links.add(link("self", base));
        if ("in_progress".equals(status)) {
            links.add(link("update", base));
            links.add(link("complete", base + "/complete"));
            links.add(link("cancel", base + "/cancel"));
        }
        body.put("links", links);
        if (orderId != null) {
            Map<String, Object> order = new LinkedHashMap<>();
            order.put("id", String.valueOf(orderId));
            order.put("checkout_session_id", checkoutSessionId);
            order.put("permalink_url", claims.permalink(orderId));
            body.put("order", order);
        }
        return body;
    }

    public static long total(List<AgentStoredLine> lines) {
        return lines.stream().mapToLong(AgentStoredLine::lineTotal).sum();
    }

    private static Map<String, Object> money(String type, long amount) {
        return Map.of("type", type, "amount", amount);
    }

    private static Map<String, Object> labelAmount(String label, long amount) {
        return Map.of("label", label, "amount", amount);
    }

    private static Map<String, Object> link(String rel, String href) {
        return Map.of("rel", rel, "href", href);
    }
}
