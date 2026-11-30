package com.onlineshop.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 支付超时任务：定时取消下单后长时间未支付的订单并释放预占库存。
 * 扫描间隔与超时时长都可配置，测试环境可调短。
 *
 * @author 高佳豪
 * @date 2026-11-30
 */
@Component
@RequiredArgsConstructor
public class OrderTimeoutTask {

    private final OrderService orderService;

    @Scheduled(initialDelayString = "${shop.order.timeout-initial-delay-ms:60000}",
            fixedDelayString = "${shop.order.timeout-scan-ms:60000}")
    public void cancelTimeoutOrders() {
        orderService.cancelTimeoutOrders();
    }
}
