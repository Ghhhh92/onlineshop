package com.onlineshop.enums;

/**
 * 退款状态：成功、失败。本迭代按沙箱方式实现，正常情况下都是成功。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
public enum RefundStatus {

    SUCCESS("退款成功"),
    FAILED("退款失败");

    private final String desc;

    RefundStatus(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }
}
