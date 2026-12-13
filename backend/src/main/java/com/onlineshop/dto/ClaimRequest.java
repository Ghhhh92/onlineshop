package com.onlineshop.dto;

/**
 * 认领订单时可选提交手机号后四位；订单没有真实手机号时可以为空。
 */
public record ClaimRequest(String phoneLast4) {
}
