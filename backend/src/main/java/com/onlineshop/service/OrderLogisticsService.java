package com.onlineshop.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.common.BizException;
import com.onlineshop.dto.LogisticsInfo;
import com.onlineshop.dto.LogisticsNodeRequest;
import com.onlineshop.entity.CustomerOrder;
import com.onlineshop.entity.OrderLogisticsNode;
import com.onlineshop.enums.OrderStatus;
import com.onlineshop.mapper.CustomerOrderMapper;
import com.onlineshop.mapper.OrderLogisticsNodeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderLogisticsService {
    private final CustomerOrderMapper orders;
    private final OrderLogisticsNodeMapper nodes;

    public LogisticsInfo customerLogistics(Long customerId, Long orderId) {
        CustomerOrder order = orders.selectById(orderId);
        if (order == null || !order.getCustomerId().equals(customerId)) {
            throw new BizException(404, "订单不存在");
        }
        return info(order);
    }

    public LogisticsInfo sellerLogistics(Long orderId) {
        CustomerOrder order = orders.selectById(orderId);
        if (order == null) {
            throw new BizException(404, "订单不存在");
        }
        return info(order);
    }

    @Transactional
    public LogisticsInfo append(Long orderId, LogisticsNodeRequest request) {
        CustomerOrder order = orders.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BizException(404, "订单不存在");
        }
        if (order.getStatus() != OrderStatus.SHIPPED && order.getStatus() != OrderStatus.COMPLETED) {
            throw new BizException("只有已发货或交易完成的订单可以追加物流节点");
        }

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        OrderLogisticsNode node = new OrderLogisticsNode();
        node.setOrderId(orderId);
        node.setStatus(request.status().trim());
        node.setDescription(request.description().trim());
        node.setNodeTime(request.time() == null ? now : request.time().truncatedTo(ChronoUnit.SECONDS));
        node.setCreateTime(now);
        nodes.insert(node);
        return info(order);
    }

    private LogisticsInfo info(CustomerOrder order) {
        List<LogisticsInfo.Node> timeline = nodes.selectList(Wrappers.<OrderLogisticsNode>lambdaQuery()
                        .eq(OrderLogisticsNode::getOrderId, order.getId())
                        .orderByAsc(OrderLogisticsNode::getNodeTime, OrderLogisticsNode::getId))
                .stream().map(node -> new LogisticsInfo.Node(node.getId(), node.getStatus(),
                        node.getDescription(), node.getNodeTime())).toList();
        return new LogisticsInfo(order.getLogisticsCompany(), order.getTrackingNo(), timeline);
    }
}
