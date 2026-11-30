package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.onlineshop.enums.RefundStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单退款记录，对应 order_refund 表。取消已支付订单、售后退款都写一条，用于对账。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
@Data
@TableName("order_refund")
public class OrderRefund {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 退款单号 */
    private String refundNo;

    /** 订单 id */
    private Long orderId;

    /** 售后申请 id，取消订单退款时为空 */
    private Long afterSaleId;

    /** 退款金额 */
    private BigDecimal amount;

    /** 退款状态 */
    private RefundStatus status;

    /** 退款时间 */
    private LocalDateTime refundTime;

    /** 创建时间 */
    private LocalDateTime createTime;
}
