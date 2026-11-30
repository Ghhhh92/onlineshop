package com.onlineshop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.entity.OrderPayment;
import com.onlineshop.enums.PaymentStatus;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 支付单数据访问。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
@Mapper
public interface OrderPaymentMapper extends BaseMapper<OrderPayment> {

    /**
     * 某笔订单最近一次支付单
     */
    default OrderPayment selectLatestByOrderId(Long orderId) {
        return selectOne(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, orderId)
                .orderByDesc(OrderPayment::getId)
                .last("LIMIT 1"));
    }

    /**
     * 某笔订单还没完成支付的支付单，没有时返回 null
     */
    default OrderPayment selectInitByOrderId(Long orderId) {
        return selectOne(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, orderId)
                .eq(OrderPayment::getStatus, PaymentStatus.INIT)
                .orderByDesc(OrderPayment::getId)
                .last("LIMIT 1"));
    }

    /**
     * 按支付单号查，不存在时返回 null
     */
    default OrderPayment selectByPaymentNo(String paymentNo) {
        return selectOne(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getPaymentNo, paymentNo));
    }

    /**
     * 某笔订单的全部支付尝试，按时间倒序（对账用）
     */
    default List<OrderPayment> selectByOrderId(Long orderId) {
        return selectList(Wrappers.<OrderPayment>lambdaQuery()
                .eq(OrderPayment::getOrderId, orderId)
                .orderByDesc(OrderPayment::getId));
    }
}
