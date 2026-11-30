package com.onlineshop.enums;

/**
 * 订单状态（挑战需求 C）。
 * <p>
 * 7 个流转状态：客户下单 → 待支付 → 已支付 → 商家确认 → 备货完成 → 开始发货 → 交易完成。
 * 「已取消」是取消后的终态标记，不计入 7 个流转状态。
 * <p>
 * 取消规则：客户可在「开始发货」之前取消，商家可取消到「交易完成」之前；
 * 已支付订单取消时按原路退回（模拟退款）。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
public enum OrderStatus {

    PENDING("客户下单"),
    UNPAID("待支付"),
    PAID("已支付"),
    CONFIRMED("商家确认"),
    PREPARED("备货完成"),
    SHIPPED("开始发货"),
    COMPLETED("交易完成"),
    CANCELED("已取消");

    private final String desc;

    OrderStatus(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

    /**
     * 判断当前状态是否可以流转到目标状态
     */
    public boolean canTransitTo(OrderStatus target) {
        if (target == null) {
            return false;
        }
        return switch (this) {
            case PENDING -> target == UNPAID || target == CANCELED;
            case UNPAID -> target == PAID || target == CANCELED;
            case PAID -> target == CONFIRMED || target == CANCELED;
            case CONFIRMED -> target == PREPARED || target == CANCELED;
            case PREPARED -> target == SHIPPED || target == CANCELED;
            case SHIPPED -> target == COMPLETED || target == CANCELED;
            case COMPLETED, CANCELED -> false;
        };
    }

    /**
     * 是否还没支付：客户下单、待支付两种状态
     */
    public boolean unpaid() {
        return this == PENDING || this == UNPAID;
    }

    /**
     * 客户能否取消：开始发货之前的五个状态（含未支付与已支付）
     */
    public boolean cancelableByCustomer() {
        return this == PENDING || this == UNPAID || this == PAID
                || this == CONFIRMED || this == PREPARED;
    }

    /**
     * 商家能否取消：交易完成之前的六个状态，含已发货
     */
    public boolean cancelableBySeller() {
        return this == PENDING || this == UNPAID || this == PAID
                || this == CONFIRMED || this == PREPARED || this == SHIPPED;
    }
}
