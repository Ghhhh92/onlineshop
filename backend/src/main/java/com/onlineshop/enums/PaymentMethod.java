package com.onlineshop.enums;

/**
 * 支付方式（挑战需求 C）：银行卡、信用卡、支付宝、微信。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
public enum PaymentMethod {

    BANK_CARD("银行卡"),
    CREDIT_CARD("信用卡"),
    ALIPAY("支付宝"),
    WECHAT("微信");

    private final String desc;

    PaymentMethod(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }
}
