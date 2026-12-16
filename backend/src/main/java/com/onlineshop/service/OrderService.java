package com.onlineshop.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.onlineshop.common.BizException;
import com.onlineshop.common.Pages;
import com.onlineshop.dto.OrderDetail;
import com.onlineshop.dto.OrderLine;
import com.onlineshop.dto.PageResult;
import com.onlineshop.dto.ShipOrderRequest;
import com.onlineshop.dto.AddressRequest;
import com.onlineshop.entity.AfterSale;
import com.onlineshop.entity.Customer;
import com.onlineshop.entity.CustomerAddress;
import com.onlineshop.entity.CustomerOrder;
import com.onlineshop.entity.CustomerOrderItem;
import com.onlineshop.entity.OrderPayment;
import com.onlineshop.entity.OrderRefund;
import com.onlineshop.entity.Product;
import com.onlineshop.enums.OrderSource;
import com.onlineshop.enums.OrderStatus;
import com.onlineshop.enums.PaymentMethod;
import com.onlineshop.enums.PaymentStatus;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.enums.RefundStatus;
import com.onlineshop.mapper.AfterSaleMapper;
import com.onlineshop.mapper.CustomerMapper;
import com.onlineshop.mapper.CustomerOrderItemMapper;
import com.onlineshop.mapper.CustomerOrderMapper;
import com.onlineshop.mapper.OrderPaymentMapper;
import com.onlineshop.mapper.OrderRefundMapper;
import com.onlineshop.mapper.ProductMapper;
import com.onlineshop.statemachine.OrderStateMachine;
import com.onlineshop.statemachine.ProductStateMachine;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.onlineshop.dto.PaymentInfo;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 订单服务（挑战需求 B）：下单、商家推进、客户/商家取消、订单查询。
 * <p>
 * 状态推进全部经过 {@link OrderStateMachine} 校验；库存在「交易完成」时按明细数量原子扣减，
 * 「开始发货」只校验「已发货量 + 本单数量 ≤ 当前库存」，不扣库存。
 *
 * @author 高佳豪
 * @date 2026-11-17
 */
@Service
@RequiredArgsConstructor
public class OrderService {

    /** 单件商品一次下单的数量上限，与购物车一致 */
    private static final int MAX_QUANTITY = 999;

    private static final DateTimeFormatter ORDER_NO_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final CustomerOrderMapper orderMapper;
    private final CustomerOrderItemMapper itemMapper;
    private final CustomerMapper customerMapper;
    private final CustomerAddressService addresses;
    private final ProductMapper productMapper;
    private final OrderPaymentMapper paymentMapper;
    private final OrderRefundMapper refundMapper;
    private final AfterSaleMapper afterSaleMapper;
    private final OrderStateMachine orderStateMachine;
    private final ProductStateMachine productStateMachine;

    /** 未支付订单的超时时长（小时），默认 24；测试环境可调短 */
    @Value("${shop.order.pay-timeout-hours:24}")
    private long payTimeoutHours = 24;

    private final SecureRandom random = new SecureRandom();
    /** 同一秒内递增生成序号，避免同秒多笔单号随机碰撞 */
    private final Object noLock = new Object();
    private String noSecond = "";
    private int noSequence = -1;

    // ===== 下单 =====

    /**
     * 下单：逐商品校验「在售 + 库存不少于数量」，任一不满足整单拦截。
     * 下单只校验不扣库存，订单进入「客户下单」。
     *
     * @param customerId 下单客户
     * @param lines      商品与数量，同商品重复出现时合并
     */
    @Transactional
    public OrderDetail place(Long customerId, List<OrderLine> lines, Long addressId) {
        return place(customerId, lines, addresses.forOrder(customerId, addressId), null, null, OrderSource.WEB);
    }

    /**
     * 智能体完成结算时使用：显式传入地址则沿用 Web 地址；未传地址也允许先生成订单，
     * 由买家之后在 Web 商城补充。ACP 订单直接扣减 stock，初始状态为 UNPAID。
     */
    @Transactional
    public OrderDetail placeForAgent(Long customerId, List<OrderLine> lines, Long addressId,
                                     String buyerName, String buyerPhone) {
        CustomerAddress address = addressId == null ? null : addresses.forOrder(customerId, addressId);
        return place(customerId, lines, address, buyerName, buyerPhone, OrderSource.AGENT);
    }

    private OrderDetail place(Long customerId, List<OrderLine> lines, CustomerAddress address,
                              String buyerName, String buyerPhone, OrderSource source) {
        List<CustomerOrderItem> items = buildItems(lines, source);
        BigDecimal total = items.stream()
                .map(item -> item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2);

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        CustomerOrder order = new CustomerOrder();
        order.setOrderNo(nextOrderNo(now));
        order.setCustomerId(customerId);
        order.setStatus(source == OrderSource.AGENT ? OrderStatus.UNPAID : OrderStatus.PENDING);
        order.setSource(source);
        if (source == OrderSource.AGENT) {
            order.setAgentCustomerId(customerId);
        }
        order.setTotalAmount(total);
        if (address != null) {
            order.setReceiverName(address.getReceiverName());
            order.setReceiverPhone(address.getPhone());
            order.setReceiverAddress(address.getRegion() + " " + address.getDetail());
        } else {
            order.setReceiverName(buyerName == null || buyerName.isBlank() ? "智能体买家" : buyerName);
            order.setReceiverPhone(buyerPhone == null ? "00000000000" : buyerPhone);
            order.setReceiverAddress("待买家在 Web 商城补充收货地址");
        }
        order.setCreateTime(now);
        order.setUpdateTime(now);
        orderMapper.insert(order);

        for (CustomerOrderItem item : items) {
            item.setOrderId(order.getId());
            itemMapper.insert(item);
            boolean stockOk = source == OrderSource.AGENT
                    ? productMapper.decreaseStock(item.getProductId(), item.getQuantity())
                    : productMapper.reserveStock(item.getProductId(), item.getQuantity());
            if (!stockOk) {
                throw new BizException("商品「" + item.getProductName() + "」库存不足");
            }
        }
        return OrderDetail.of(order, items);
    }

    /**
     * 校验商品并生成明细，同商品合并数量。商品名与单价在下单时固定下来作为快照。
     */
    private List<CustomerOrderItem> buildItems(List<OrderLine> lines, OrderSource source) {
        if (lines == null || lines.isEmpty()) {
            throw new BizException("请选择要购买的商品");
        }
        Map<Long, Integer> merged = new LinkedHashMap<>();
        for (OrderLine line : lines) {
            if (line == null || line.productId() == null) {
                throw new BizException("商品不能为空");
            }
            if (line.quantity() < 1 || line.quantity() > MAX_QUANTITY) {
                throw new BizException("每件商品的数量需在 1～" + MAX_QUANTITY + " 之间");
            }
            merged.merge(line.productId(), line.quantity(), Integer::sum);
        }

        List<CustomerOrderItem> items = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : merged.entrySet()) {
            Product product = productMapper.selectById(entry.getKey());
            if (product == null) {
                throw new BizException("商品不存在");
            }
            if (product.getStatus() != ProductStatus.ON_SALE) {
                throw new BizException("商品「" + product.getName() + "」已下架，不能下单");
            }
            int available = source == OrderSource.AGENT
                    ? (product.getStock() == null ? 0 : product.getStock())
                    : (product.getStock() == null ? 0 : product.getStock())
                    - (product.getReservedStock() == null ? 0 : product.getReservedStock());
            if (available < entry.getValue()) {
                throw new BizException("商品「" + product.getName() + "」库存不足");
            }
            CustomerOrderItem item = new CustomerOrderItem();
            item.setProductId(product.getId());
            item.setProductName(product.getName());
            item.setPrice(product.getPrice());
            item.setQuantity(entry.getValue());
            items.add(item);
        }
        return items;
    }

    // ===== 支付 =====

    /**
     * 发起支付：客户下单 → 待支付，并生成支付单。
     * 已经在待支付的订单再次发起时，复用未完成的支付单，只更新支付方式。
     */
    @Transactional
    public PaymentInfo startPayment(Long customerId, Long orderId, PaymentMethod method) {
        CustomerOrder order = getForUpdate(orderId);
        requireOwner(order, customerId);
        if (order.getStatus() == OrderStatus.PENDING) {
            orderStateMachine.pay(order);
        } else if (order.getStatus() != OrderStatus.UNPAID) {
            throw new BizException("当前状态不可支付");
        }

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        OrderPayment payment = paymentMapper.selectInitByOrderId(orderId);
        if (payment == null) {
            payment = new OrderPayment();
            payment.setPaymentNo(nextNo("P", now));
            payment.setOrderId(orderId);
            payment.setMethod(method);
            payment.setAmount(order.getTotalAmount());
            payment.setStatus(PaymentStatus.INIT);
            payment.setCreateTime(now);
            paymentMapper.insert(payment);
        } else {
            payment.setMethod(method);
            paymentMapper.updateById(payment);
        }
        orderMapper.updateById(order);
        return PaymentInfo.of(payment);
    }

    /**
     * 模拟支付结果：成功时待支付 → 已支付；失败时支付单置为失败，订单留在待支付可重新发起。
     * 同一支付单重复确认成功按幂等处理。
     */
    @Transactional
    public OrderDetail confirmPayment(Long customerId, Long orderId, String paymentNo, boolean success) {
        CustomerOrder order = getForUpdate(orderId);
        requireOwner(order, customerId);
        OrderPayment payment = paymentMapper.selectByPaymentNo(paymentNo);
        if (payment == null || !payment.getOrderId().equals(orderId)) {
            throw new BizException(404, "支付单不存在");
        }
        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            return detailOf(order);
        }
        if (order.getStatus() != OrderStatus.UNPAID) {
            throw new BizException("当前状态不可支付");
        }

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        if (!success) {
            payment.setStatus(PaymentStatus.FAILED);
            paymentMapper.updateById(payment);
            return detailOf(order);
        }
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setPayTime(now);
        paymentMapper.updateById(payment);

        order.setPayMethod(payment.getMethod());
        order.setPayTime(now);
        orderStateMachine.paid(order);
        orderMapper.updateById(order);
        return detailOf(order);
    }

    /**
     * 查询订单最近一次支付单，没有时返回 null
     */
    public PaymentInfo latestPayment(Long customerId, Long orderId) {
        CustomerOrder order = orderMapper.selectById(orderId);
        if (order == null || !order.getCustomerId().equals(customerId)) {
            throw new BizException(404, "订单不存在");
        }
        OrderPayment payment = paymentMapper.selectLatestByOrderId(orderId);
        return payment == null ? null : PaymentInfo.of(payment);
    }

    // ===== 商家推进状态 =====

    /**
     * 买家在 Web 给已生成订单补填/修改收货地址。
     * 发货前都可以补；发货后地址已用于物流，不再允许修改。
     */
    @Transactional
    public OrderDetail updateAddress(Long customerId, Long orderId, AddressRequest request) {
        CustomerOrder order = getForUpdate(orderId);
        requireOwner(order, customerId);
        if (order.getStatus() == OrderStatus.SHIPPED
                || order.getStatus() == OrderStatus.COMPLETED
                || order.getStatus() == OrderStatus.CANCELED) {
            throw new BizException("订单已发货或已结束，不能修改收货地址");
        }
        order.setReceiverName(request.receiverName().trim());
        order.setReceiverPhone(request.phone().trim());
        order.setReceiverAddress(request.region().trim() + " " + request.detail().trim());
        order.setUpdateTime(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        orderMapper.updateById(order);
        return detailOf(order);
    }
    /**
     * 商家确认：已支付 → 商家确认（未支付订单不能确认）
     */
    @Transactional
    public OrderDetail confirm(Long orderId) {
        CustomerOrder order = getForUpdate(orderId);
        orderStateMachine.confirm(order);
        orderMapper.updateById(order);
        return detailOf(order);
    }

    /**
     * 备货完成：商家确认 → 备货完成
     */
    @Transactional
    public OrderDetail prepare(Long orderId) {
        CustomerOrder order = getForUpdate(orderId);
        orderStateMachine.prepare(order);
        orderMapper.updateById(order);
        return detailOf(order);
    }

    /**
     * 开始发货：备货完成 → 开始发货。
     * Web 订单下单时已经预占库存，这里只确认本单的预占量仍然有效；
     * ACP 订单在 complete 时已直扣 stock，不再检查预占量。
     */
    @Transactional
    public OrderDetail ship(Long orderId, ShipOrderRequest request) {
        CustomerOrder order = getForUpdate(orderId);
        if (order.getStatus() != OrderStatus.PREPARED) {
            throw new BizException("只有备货完成的订单可以发货");
        }
        requireAddressComplete(order);
        List<CustomerOrderItem> items = reservedItems(orderId);
        for (CustomerOrderItem item : items) {
            Product product = productMapper.selectById(item.getProductId());
            if (product == null) {
                throw new BizException("商品「" + item.getProductName() + "」不存在，无法发货");
            }
            if (order.getSource() != OrderSource.AGENT) {
                int reserved = product.getReservedStock() == null ? 0 : product.getReservedStock();
                if (reserved < item.getQuantity()) {
                    throw new BizException("商品「" + item.getProductName() + "」库存不足，无法发货");
                }
            }
        }
        order.setLogisticsCompany(request.logisticsCompany().trim());
        order.setTrackingNo(request.trackingNo().trim());
        orderStateMachine.ship(order);
        orderMapper.updateById(order);
        return detailOf(order);
    }

    /**
     * 客户确认收货：开始发货 → 交易完成。
     * Web 订单逐商品把预占转为实际扣减；ACP 订单在 complete 时已扣 stock，只做状态流转。
     */
    @Transactional
    public OrderDetail confirmReceipt(Long customerId, Long orderId) {
        CustomerOrder order = getForUpdate(orderId);
        requireOwner(order, customerId);
        if (order.getStatus() != OrderStatus.SHIPPED) {
            throw new BizException("只有开始发货的订单可以确认收货");
        }
        List<CustomerOrderItem> items = reservedItems(orderId);
        if (order.getSource() != OrderSource.AGENT) {
            for (CustomerOrderItem item : items) {
                if (!productMapper.completeReservation(item.getProductId(), item.getQuantity())) {
                    throw new BizException("商品「" + item.getProductName() + "」库存不足，无法完成交易");
                }
            }
        }
        for (CustomerOrderItem item : items) {
            Product product = productMapper.selectById(item.getProductId());
            if (product != null && product.getStatus() == ProductStatus.ON_SALE
                    && product.getStock() != null && product.getStock() == 0) {
                productStateMachine.sellOut(product);
                productMapper.updateById(product);
            }
        }
        orderStateMachine.complete(order);
        orderMapper.updateById(order);
        return detailOf(order);
    }

    // ===== 取消 =====

    /**
     * 客户取消：只能取消自己的订单，且只能在「开始发货」之前。
     * 取消时释放预占库存；已支付订单写一条退款记录。
     */
    @Transactional
    public OrderDetail cancelByCustomer(Long customerId, Long orderId) {
        CustomerOrder order = getForUpdate(orderId);
        requireOwner(order, customerId);
        cancelAndRestock(order, true);
        return detailOf(order);
    }

    /**
     * 商家取消：交易完成之前都可以取消，含已发货。
     * 取消时释放预占库存；已支付订单写一条退款记录。
     */
    @Transactional
    public OrderDetail cancelBySeller(Long orderId) {
        CustomerOrder order = getForUpdate(orderId);
        cancelAndRestock(order, false);
        return detailOf(order);
    }

    /**
     * 支付超时：客户下单 / 待支付状态超过配置时长未支付，自动取消并释放预占。
     *
     * @return 本次取消的订单数
     */
    @Transactional
    public int cancelTimeoutOrders() {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(payTimeoutHours);
        int canceled = 0;
        for (CustomerOrder candidate : orderMapper.selectUnpaidCreatedBefore(cutoff)) {
            CustomerOrder order = orderMapper.selectByIdForUpdate(candidate.getId());
            if (order == null || !order.getStatus().unpaid()) {
                continue;
            }
            cancelAndRestock(order, true);
            canceled++;
        }
        return canceled;
    }

    // ===== 查询 =====

    /**
     * 客户自己的订单，按下单时间倒序分页
     */
    public PageResult<OrderDetail> customerOrders(Long customerId, int page, int size, OrderStatus status) {
        return toPageResult(orderMapper.selectCustomerPage(Pages.of(page, size), customerId, status), false);
    }

    /**
     * 卖家看到的全部订单（单卖家），按下单时间倒序分页，带下单客户信息
     */
    public PageResult<OrderDetail> sellerOrders(int page, int size, OrderStatus status) {
        return toPageResult(orderMapper.selectSellerPage(Pages.of(page, size), status), true);
    }

    /**
     * 客户查看自己的订单详情，别人的订单按不存在处理
     */
    public OrderDetail customerOrderDetail(Long customerId, Long orderId) {
        CustomerOrder order = orderMapper.selectById(orderId);
        if (order == null || !order.getCustomerId().equals(customerId)) {
            throw new BizException(404, "订单不存在");
        }
        return detailOf(order);
    }

    /**
     * 卖家查看订单详情，带下单客户信息
     */
    public OrderDetail sellerOrderDetail(Long orderId) {
        CustomerOrder order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(404, "订单不存在");
        }
        Customer customer = customerMapper.selectById(order.getCustomerId());
        List<CustomerOrderItem> items = itemMapper.selectByOrderId(orderId);
        return OrderDetail.of(order, items, customer == null ? null : customer.getUsername(),
                customer == null ? null : customer.getPhone(), eligibleAfterSaleItems(order, items, activeAfterSaleItems(order)));
    }

    // ===== 内部方法 =====

    /**
     * 客户只能操作自己的订单，别人的订单按不存在处理
     */
    private void requireOwner(CustomerOrder order, Long customerId) {
        if (!order.getCustomerId().equals(customerId)) {
            throw new BizException(404, "订单不存在");
        }
    }

    /**
     * 取消并释放库存：状态机校验 → 按订单来源回补 → 已支付订单写退款记录。
     * Web 订单释放 reserved_stock；ACP 订单直接回补 stock。
     */
    private void cancelAndRestock(CustomerOrder order, boolean byCustomer) {
        boolean paid = isPaid(order.getStatus());
        orderStateMachine.cancel(order, byCustomer);
        if (order.getSource() == OrderSource.AGENT) {
            restockDirect(order);
        } else {
            releaseReservations(order);
        }
        if (paid) {
            BigDecimal refunded = refundMapper.selectByOrderId(order.getId()).stream()
                    .filter(refund -> refund.getStatus() == RefundStatus.SUCCESS)
                    .map(OrderRefund::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal balance = order.getTotalAmount().subtract(refunded);
            if (balance.signum() > 0) {
                refund(order, null, balance);
            }
        }
        orderMapper.updateById(order);
    }

    /**
     * 已支付及之后、未完成的状态：取消时需要退款
     */
    private static boolean isPaid(OrderStatus status) {
        return status == OrderStatus.PAID || status == OrderStatus.CONFIRMED
                || status == OrderStatus.PREPARED || status == OrderStatus.SHIPPED;
    }

    /**
     * 释放订单明细占用的预占库存
     */
    private void releaseReservations(CustomerOrder order) {
        for (CustomerOrderItem item : reservedItems(order.getId())) {
            productMapper.releaseReservation(item.getProductId(), item.getQuantity());
        }
    }

    /**
     * ACP 订单取消/超时：直接回补 stock。
     */
    private void restockDirect(CustomerOrder order) {
        for (CustomerOrderItem item : reservedItems(order.getId())) {
            productMapper.increaseStock(item.getProductId(), item.getQuantity());
        }
    }

    /**
     * 发货前必须确认收货地址已补齐；ACP 订单可能先生成无地址订单。
     */
    private void requireAddressComplete(CustomerOrder order) {
        String address = order.getReceiverAddress();
        String phone = order.getReceiverPhone();
        if (address == null || address.isBlank() || address.contains("待买家在 Web 商城补充收货地址")
                || phone == null || phone.isBlank() || "00000000000".equals(phone)) {
            throw new BizException("请先补充收货地址再发货");
        }
    }

    private List<CustomerOrderItem> reservedItems(Long orderId) {
        Set<Long> returned = Set.copyOf(afterSaleMapper.returnedItems(orderId));
        return itemMapper.selectByOrderId(orderId).stream()
                .filter(item -> !returned.contains(item.getId())).toList();
    }

    /**
     * 写一条退款记录，用于对账；本迭代按沙箱方式直接记为成功
     */
    void refund(CustomerOrder order, Long afterSaleId, BigDecimal amount) {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        OrderRefund refund = new OrderRefund();
        refund.setRefundNo(nextNo("R", now));
        refund.setOrderId(order.getId());
        refund.setAfterSaleId(afterSaleId);
        refund.setAmount(amount);
        refund.setStatus(RefundStatus.SUCCESS);
        refund.setRefundTime(now);
        refund.setCreateTime(now);
        refundMapper.insert(refund);
    }

    private CustomerOrder getForUpdate(Long orderId) {
        CustomerOrder order = orderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BizException(404, "订单不存在");
        }
        return order;
    }

    private OrderDetail detailOf(CustomerOrder order) {
        List<CustomerOrderItem> items = itemMapper.selectByOrderId(order.getId());
        return OrderDetail.of(order, items, null, null, eligibleAfterSaleItems(order, items, activeAfterSaleItems(order)));
    }

    private Set<Long> activeAfterSaleItems(CustomerOrder order) {
        if (!AfterSaleService.canApply(order.getStatus())) {
            return Set.of();
        }
        return afterSaleMapper.activeForOrders(List.of(order.getId())).stream()
                .map(AfterSale::getOrderItemId).collect(Collectors.toSet());
    }

    private List<Long> eligibleAfterSaleItems(CustomerOrder order, List<CustomerOrderItem> items, Set<Long> activeItems) {
        if (!AfterSaleService.canApply(order.getStatus())) {
            return List.of();
        }
        return items.stream().map(CustomerOrderItem::getId).filter(id -> !activeItems.contains(id)).toList();
    }

    /**
     * 一页订单的明细一次查出来再按订单分组，避免逐条查询；
     * 卖家视角再批量查一次客户，填充下单人信息。
     */
    private PageResult<OrderDetail> toPageResult(Page<CustomerOrder> result, boolean withCustomer) {
        List<Long> orderIds = result.getRecords().stream().map(CustomerOrder::getId).toList();
        Map<Long, List<CustomerOrderItem>> itemsByOrder = itemMapper.selectByOrderIds(orderIds).stream()
                .collect(Collectors.groupingBy(CustomerOrderItem::getOrderId, LinkedHashMap::new,
                        Collectors.toCollection(ArrayList::new)));
        Map<Long, Customer> customers = withCustomer ? customersOf(result.getRecords()) : Map.of();
        Set<Long> activeItems = orderIds.isEmpty() ? Set.of() : afterSaleMapper.activeForOrders(orderIds).stream()
                .map(AfterSale::getOrderItemId).collect(Collectors.toSet());
        List<OrderDetail> details = result.getRecords().stream()
                .map(order -> {
                    Customer customer = customers.get(order.getCustomerId());
                    List<CustomerOrderItem> items = itemsByOrder.getOrDefault(order.getId(), List.of());
                    return OrderDetail.of(order, items, customer == null ? null : customer.getUsername(),
                            customer == null ? null : customer.getPhone(), eligibleAfterSaleItems(order, items, activeItems));
                })
                .toList();
        return new PageResult<>(details, result.getTotal());
    }

    /**
     * 这一页订单的下单客户，一次查完
     */
    private Map<Long, Customer> customersOf(List<CustomerOrder> orders) {
        List<Long> customerIds = orders.stream().map(CustomerOrder::getCustomerId).distinct().toList();
        if (customerIds.isEmpty()) {
            return Map.of();
        }
        return customerMapper.selectBatchIds(customerIds).stream()
                .collect(Collectors.toMap(Customer::getId, Function.identity()));
    }

    /**
     * 订单号：下单时间到秒 + 4 位随机数字，唯一性由数据库唯一索引兜底
     */
    private String nextOrderNo(LocalDateTime now) {
        return nextNo("", now);
    }

    /**
     * 支付单号、退款单号等业务编号：前缀 + 时间到秒 + 4 位序号。
     * 同一秒内用递增序号而不是独立随机数，避免同秒多笔退款/支付随机碰撞；
     * 跨秒重新随机取起点，保持不可预测性。
     */
    private String nextNo(String prefix, LocalDateTime now) {
        String second = now.format(ORDER_NO_TIME);
        synchronized (noLock) {
            if (!second.equals(noSecond)) {
                noSecond = second;
                noSequence = random.nextInt(10000);
            } else {
                noSequence = (noSequence + 1) % 10000;
            }
            return prefix + second + String.format("%04d", noSequence);
        }
    }
}
