package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.onlineshop.enums.OrderSource;
import com.onlineshop.enums.OrderStatus;
import com.onlineshop.enums.PaymentMethod;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 客户订单，对应 customer_order 表。
 *
 * @author 高佳豪
 * @date 2026-11-17
 */
@Data
@TableName("customer_order")
public class CustomerOrder {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号，展示与沟通用 */
    private String orderNo;

    /** 下单客户 id */
    private Long customerId;

    /** 订单状态，在库里存枚举名 */
    private OrderStatus status;

    /** 订单来源：Web 商城或智能体 */
    private OrderSource source;

    /** 智能体订单原始客户 id，买家认领后仍保留用于审计 */
    private Long agentCustomerId;

    /** 订单认领 token 的 SHA-256，不保存明文 */
    private String claimTokenHash;

    /** 认领链接过期时间 */
    private LocalDateTime claimExpiresAt;

    /** 买家在 Web 认领时间 */
    private LocalDateTime claimedAt;

    /** 订单总金额 */
    private BigDecimal totalAmount;

    /** 支付方式，未支付时为空 */
    private PaymentMethod payMethod;

    /** 支付成功时间，未支付时为空 */
    private LocalDateTime payTime;

    private String receiverName;
    private String receiverPhone;
    private String receiverAddress;

    private String logisticsCompany;
    private String trackingNo;

    /** 下单时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}
