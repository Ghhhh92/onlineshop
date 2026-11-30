package com.onlineshop.dto;

import com.onlineshop.entity.OrderPayment;
import com.onlineshop.enums.PaymentMethod;
import com.onlineshop.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 支付单信息，返回给收银台页面。
 *
 * @param paymentNo 支付单号
 * @param orderId   订单 id
 * @param method    支付方式
 * @param amount    支付金额
 * @param status    支付单状态
 * @param payTime   支付成功时间
 * @author 高佳豪
 * @date 2026-11-30
 */
public record PaymentInfo(String paymentNo, Long orderId, PaymentMethod method, BigDecimal amount,
                          PaymentStatus status, LocalDateTime payTime) {

    public static PaymentInfo of(OrderPayment payment) {
        return new PaymentInfo(payment.getPaymentNo(), payment.getOrderId(), payment.getMethod(),
                payment.getAmount(), payment.getStatus(), payment.getPayTime());
    }
}
