package com.onlineshop.enums;

/**
 * 支付单状态：待支付、成功、失败。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
public enum PaymentStatus {

    INIT("待支付"),
    SUCCESS("支付成功"),
    FAILED("支付失败");

    private final String desc;

    PaymentStatus(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }
}
