package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.onlineshop.enums.PaymentMethod;
import com.onlineshop.enums.PaymentStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单支付单，对应 order_payment 表。一次支付尝试一条，失败后重新发起会生成新记录。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
@Data
@TableName("order_payment")
public class OrderPayment {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 支付单号 */
    private String paymentNo;

    /** 订单 id */
    private Long orderId;

    /** 支付方式 */
    private PaymentMethod method;

    /** 支付金额 */
    private BigDecimal amount;

    /** 支付单状态 */
    private PaymentStatus status;

    /** 支付成功时间 */
    private LocalDateTime payTime;

    /** 创建时间 */
    private LocalDateTime createTime;
}
