package com.onlineshop.dto;

import java.math.BigDecimal;

/**
 * 订单认领页摘要：未登录只返回脱敏信息；登录且已认领才返回订单 id。
 */
public record ClaimSummary(Long orderId, String orderNo, String status, String statusText,
                           BigDecimal totalAmount, int itemCount,
                           String receiverName, String receiverPhone, String receiverAddress,
                           boolean claimed, boolean canClaim, boolean canOperate,
                           boolean requiresPhoneLast4, boolean expired) {
}
