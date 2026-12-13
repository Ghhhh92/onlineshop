package com.onlineshop.enums;

/**
 * 订单来源：Web 商城下单或智能体结算生成。
 */
public enum OrderSource {

    WEB("Web 商城"),
    AGENT("智能体");

    private final String desc;

    OrderSource(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }
}
