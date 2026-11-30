package com.onlineshop.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 模拟支付结果：支付单号与是否成功。
 *
 * @param paymentNo 支付单号
 * @param success   支付是否成功
 * @author 高佳豪
 * @date 2026-11-30
 */
public record PaymentConfirmRequest(@NotBlank(message = "支付单号不能为空") String paymentNo,
                                    boolean success) {
}
