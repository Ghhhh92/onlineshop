package com.onlineshop.controller;

import com.onlineshop.auth.CustomerSession;
import com.onlineshop.auth.RequireCustomerLogin;
import com.onlineshop.common.Result;
import com.onlineshop.dto.CreateOrderRequest;
import com.onlineshop.dto.AddressRequest;
import com.onlineshop.dto.LogisticsInfo;
import com.onlineshop.dto.OrderDetail;
import com.onlineshop.dto.OrderLine;
import com.onlineshop.dto.PageResult;
import com.onlineshop.dto.PaymentConfirmRequest;
import com.onlineshop.dto.PaymentInfo;
import com.onlineshop.dto.PaymentRequest;
import com.onlineshop.enums.OrderStatus;
import com.onlineshop.service.OrderLogisticsService;
import com.onlineshop.service.OrderService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客户订单接口（挑战需求 B）：直接下单、我的订单、订单详情、取消订单。都需要客户登录。
 *
 * @author 高佳豪
 * @date 2026-11-17
 */
@RestController
@RequestMapping("/api/customer/order")
@RequiredArgsConstructor
public class CustomerOrderController {

    private final OrderService orderService;
    private final OrderLogisticsService logisticsService;

    /**
     * 直接下单（不经购物车），下单后订单进入「客户下单」
     */
    @RequireCustomerLogin
    @PostMapping
    public Result<OrderDetail> place(@Valid @RequestBody CreateOrderRequest request, HttpSession session) {
        Long customerId = CustomerSession.currentCustomerId(session);
        return Result.success(orderService.place(customerId,
                List.of(new OrderLine(request.getProductId(), request.getQuantity())), request.getAddressId()));
    }

    /**
     * 我的订单，按下单时间倒序分页，可按状态筛选
     */
    @RequireCustomerLogin
    @GetMapping("/list")
    public Result<PageResult<OrderDetail>> list(@RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "10") int size,
                                                @RequestParam(required = false) OrderStatus status,
                                                HttpSession session) {
        return Result.success(orderService.customerOrders(
                CustomerSession.currentCustomerId(session), page, size, status));
    }

    /**
     * 订单详情，只能看自己的订单
     */
    @RequireCustomerLogin
    @GetMapping("/{id}")
    public Result<OrderDetail> detail(@PathVariable Long id, HttpSession session) {
        return Result.success(orderService.customerOrderDetail(
                CustomerSession.currentCustomerId(session), id));
    }

    @RequireCustomerLogin
    @GetMapping("/{id}/logistics")
    public Result<LogisticsInfo> logistics(@PathVariable Long id, HttpSession session) {
        return Result.success(logisticsService.customerLogistics(CustomerSession.currentCustomerId(session), id));
    }

    /**
     * 买家给已生成订单补填/修改收货地址（ACP 订单常用）。
     */
    @RequireCustomerLogin
    @PostMapping("/{id}/address")
    public Result<OrderDetail> updateAddress(@PathVariable Long id,
                                             @Valid @RequestBody AddressRequest request,
                                             HttpSession session) {
        return Result.success(orderService.updateAddress(
                CustomerSession.currentCustomerId(session), id, request));
    }

    /**
     * 客户取消订单，只能在「开始发货」之前
     */
    @RequireCustomerLogin
    @PostMapping("/{id}/cancel")
    public Result<OrderDetail> cancel(@PathVariable Long id, HttpSession session) {
        return Result.success(orderService.cancelByCustomer(
                CustomerSession.currentCustomerId(session), id));
    }

    /**
     * 发起支付：客户下单 → 待支付，返回支付单
     */
    @RequireCustomerLogin
    @PostMapping("/{id}/payment")
    public Result<PaymentInfo> startPayment(@PathVariable Long id,
                                            @Valid @RequestBody PaymentRequest request,
                                            HttpSession session) {
        return Result.success(orderService.startPayment(
                CustomerSession.currentCustomerId(session), id, request.method()));
    }

    /**
     * 模拟支付结果：成功转已支付，失败留在待支付
     */
    @RequireCustomerLogin
    @PostMapping("/{id}/payment/confirm")
    public Result<OrderDetail> confirmPayment(@PathVariable Long id,
                                              @Valid @RequestBody PaymentConfirmRequest request,
                                              HttpSession session) {
        return Result.success(orderService.confirmPayment(
                CustomerSession.currentCustomerId(session), id, request.paymentNo(), request.success()));
    }

    /**
     * 查询当前支付单，没有时返回 null
     */
    @RequireCustomerLogin
    @GetMapping("/{id}/payment")
    public Result<PaymentInfo> payment(@PathVariable Long id, HttpSession session) {
        return Result.success(orderService.latestPayment(
                CustomerSession.currentCustomerId(session), id));
    }

    /**
     * 客户确认收货：开始发货 → 交易完成，预占库存转为实际扣减
     */
    @RequireCustomerLogin
    @PostMapping("/{id}/confirm-receipt")
    public Result<OrderDetail> confirmReceipt(@PathVariable Long id, HttpSession session) {
        return Result.success(orderService.confirmReceipt(
                CustomerSession.currentCustomerId(session), id));
    }
}
