package com.onlineshop.dto;

import com.onlineshop.enums.PaymentMethod;
import jakarta.validation.constraints.NotNull;

/**
 * 发起支付请求：支付方式。
 *
 * @param method 支付方式
 * @author 高佳豪
 * @date 2026-11-30
 */
public record PaymentRequest(@NotNull(message = "请选择支付方式") PaymentMethod method) {
}
