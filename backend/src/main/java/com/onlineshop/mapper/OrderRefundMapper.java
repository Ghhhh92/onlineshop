package com.onlineshop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.entity.OrderRefund;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 退款记录数据访问。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
@Mapper
public interface OrderRefundMapper extends BaseMapper<OrderRefund> {

    /**
     * 某笔订单的退款记录，按时间倒序（对账用）
     */
    default List<OrderRefund> selectByOrderId(Long orderId) {
        return selectList(Wrappers.<OrderRefund>lambdaQuery()
                .eq(OrderRefund::getOrderId, orderId)
                .orderByDesc(OrderRefund::getId));
    }
}
