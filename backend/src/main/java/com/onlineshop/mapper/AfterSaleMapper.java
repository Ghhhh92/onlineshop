package com.onlineshop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.entity.AfterSale;
import com.onlineshop.enums.AfterSaleResultType;
import com.onlineshop.enums.AfterSaleStatus;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface AfterSaleMapper extends BaseMapper<AfterSale> {
    default List<AfterSale> forItem(Long orderId, Long itemId) {
        return selectList(Wrappers.<AfterSale>lambdaQuery()
                .eq(AfterSale::getOrderId, orderId).eq(AfterSale::getOrderItemId, itemId));
    }

    default List<AfterSale> activeForOrders(Collection<Long> orderIds) {
        return selectList(Wrappers.<AfterSale>lambdaQuery()
                .in(AfterSale::getOrderId, orderIds).eq(AfterSale::getStatus, AfterSaleStatus.SUBMITTED));
    }

    default List<Long> returnedItems(Long orderId) {
        return selectList(Wrappers.<AfterSale>lambdaQuery().select(AfterSale::getOrderItemId)
                .eq(AfterSale::getOrderId, orderId).eq(AfterSale::getResultType, AfterSaleResultType.RETURN))
                .stream().map(AfterSale::getOrderItemId).toList();
    }
}
