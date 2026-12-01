package com.onlineshop.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onlineshop.common.BizException;
import com.onlineshop.common.Pages;
import com.onlineshop.dto.AfterSaleInfo;
import com.onlineshop.dto.AfterSaleRequest;
import com.onlineshop.dto.AfterSaleResultRequest;
import com.onlineshop.dto.PageResult;
import com.onlineshop.entity.AfterSale;
import com.onlineshop.entity.Customer;
import com.onlineshop.entity.CustomerOrder;
import com.onlineshop.entity.CustomerOrderItem;
import com.onlineshop.entity.Product;
import com.onlineshop.enums.AfterSaleResultType;
import com.onlineshop.enums.AfterSaleStatus;
import com.onlineshop.enums.OrderStatus;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.mapper.AfterSaleMapper;
import com.onlineshop.mapper.CustomerMapper;
import com.onlineshop.mapper.CustomerOrderItemMapper;
import com.onlineshop.mapper.CustomerOrderMapper;
import com.onlineshop.mapper.ProductMapper;
import com.onlineshop.statemachine.ProductStateMachine;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AfterSaleService {
    private final AfterSaleMapper applications;
    private final CustomerOrderMapper orders;
    private final CustomerOrderItemMapper items;
    private final CustomerMapper customers;
    private final ProductMapper products;
    private final ProductStateMachine productStates;
    private final OrderService orderService;
    private final AfterSaleImageService imageService;
    private final ObjectMapper json;

    static boolean canApply(OrderStatus status) {
        return switch (status) {
            case PAID, CONFIRMED, PREPARED, SHIPPED, COMPLETED -> true;
            default -> false;
        };
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AfterSaleInfo submit(Long customerId, AfterSaleRequest request) {
        CustomerOrderItem item = items.selectById(request.orderItemId());
        if (item == null) {
            throw new BizException(404, "订单明细不存在");
        }
        CustomerOrder order = orders.selectByIdForUpdate(item.getOrderId());
        if (order == null || !customerId.equals(order.getCustomerId())) {
            throw new BizException(404, "订单明细不存在");
        }
        if (!canApply(order.getStatus())) {
            throw new BizException("当前订单状态不可申请售后");
        }
        if (applications.forItem(order.getId(), item.getId()).stream()
                .anyMatch(application -> application.getStatus() == AfterSaleStatus.SUBMITTED)) {
            throw new BizException("该订单明细已有待处理的售后申请");
        }
        List<String> images = request.images() == null ? List.of() : request.images();
        if (images.stream().anyMatch(url -> !imageService.isStored(customerId, url))) {
            throw new BizException("请先上传有效的问题图片");
        }

        AfterSale application = new AfterSale();
        application.setAfterSaleNo(UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT));
        application.setOrderId(order.getId());
        application.setOrderItemId(item.getId());
        application.setCustomerId(customerId);
        application.setProductId(item.getProductId());
        application.setTitle(request.title().trim());
        application.setDescription(request.description().trim());
        application.setImages(encodeImages(images));
        application.setStatus(AfterSaleStatus.SUBMITTED);
        application.setCreateTime(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        applications.insert(application);
        return info(application, order, item, null);
    }

    public PageResult<AfterSaleInfo> list(Long customerId, int page, int size, AfterSaleStatus status) {
        var result = applications.selectPage(Pages.of(page, size), Wrappers.<AfterSale>lambdaQuery()
                .eq(customerId != null, AfterSale::getCustomerId, customerId)
                .eq(status != null, AfterSale::getStatus, status)
                .orderByDesc(AfterSale::getCreateTime, AfterSale::getId));
        return new PageResult<>(result.getRecords().stream()
                .map(application -> detailInfo(application, customerId == null)).toList(), result.getTotal());
    }

    public AfterSaleInfo detail(Long customerId, Long id) {
        return detailInfo(find(customerId, id), customerId == null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AfterSaleInfo finish(Long id, AfterSaleResultRequest request) {
        // All writers affecting the same order's refunds or reservations lock its order row first.
        AfterSale application = find(null, id);
        CustomerOrder order = orders.selectByIdForUpdate(application.getOrderId());
        application = find(null, id);
        if (application.getStatus() != AfterSaleStatus.SUBMITTED) {
            throw new BizException("该售后申请已处理");
        }
        CustomerOrderItem item = items.selectById(application.getOrderItemId());
        if (order == null || item == null) {
            throw new BizException(404, "订单明细不存在");
        }
        List<AfterSale> history = applications.forItem(order.getId(), item.getId());
        switch (request.resultType()) {
            case RETURN -> processReturn(order, item, history);
            case REFUND -> {
                BigDecimal amount = refundAmount(order, item, history, request.refundAmount());
                orderService.refund(order, id, amount);
                application.setRefundAmount(amount);
            }
            case EXCHANGE, OTHER -> { }
        }

        application.setStatus(AfterSaleStatus.FINISHED);
        application.setResultType(request.resultType());
        application.setResultRemark(request.remark());
        application.setReturnTrackingNo(request.returnTrackingNo());
        application.setFinishTime(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        applications.updateById(application);
        return info(application, order, item, customers.selectById(application.getCustomerId()));
    }

    private void processReturn(CustomerOrder order, CustomerOrderItem item, List<AfterSale> history) {
        if (!canApply(order.getStatus()) || history.stream()
                .anyMatch(application -> application.getResultType() == AfterSaleResultType.RETURN)) {
            throw new BizException("该订单明细已退货或当前状态不可退货");
        }
        if (order.getStatus() != OrderStatus.COMPLETED) {
            // Stock has not been deducted yet. Give back only this item's reservation.
            if (!products.releaseReservation(item.getProductId(), item.getQuantity())) {
                throw new BizException("商品预占库存不足，无法退货");
            }
            return;
        }

        Product product = products.selectByIdForUpdate(item.getProductId());
        if (product == null) {
            throw new BizException(404, "商品不存在");
        }
        products.increaseStock(product.getId(), item.getQuantity());
        if (product.getStatus() == ProductStatus.SALES_OUT) {
            productStates.restock(product);
            // The stock increment above is authoritative. Update only the state.
            products.update(null, Wrappers.<Product>lambdaUpdate()
                    .eq(Product::getId, product.getId()).set(Product::getStatus, product.getStatus()));
        }
    }

    private BigDecimal refundAmount(CustomerOrder order, CustomerOrderItem item, List<AfterSale> history,
                                    BigDecimal requested) {
        if (!canApply(order.getStatus()) || order.getPayTime() == null) {
            throw new BizException("只有已支付且未取消的订单可以退款");
        }
        BigDecimal itemTotal = item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
        BigDecimal amount = requested == null ? itemTotal : requested;
        BigDecimal alreadyRefunded = history.stream()
                .filter(application -> application.getResultType() == AfterSaleResultType.REFUND)
                .map(AfterSale::getRefundAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (amount.add(alreadyRefunded).compareTo(itemTotal) > 0) {
            throw new BizException("退款金额不能超过订单明细剩余可退款金额");
        }
        return amount.setScale(2);
    }

    private AfterSale find(Long customerId, Long id) {
        AfterSale application = applications.selectById(id);
        if (application == null || (customerId != null && !customerId.equals(application.getCustomerId()))) {
            throw new BizException(404, "售后申请不存在");
        }
        return application;
    }

    private AfterSaleInfo detailInfo(AfterSale application, boolean seller) {
        return info(application, orders.selectById(application.getOrderId()),
                items.selectById(application.getOrderItemId()),
                seller ? customers.selectById(application.getCustomerId()) : null);
    }

    private AfterSaleInfo info(AfterSale application, CustomerOrder order, CustomerOrderItem item, Customer customer) {
        return new AfterSaleInfo(application.getId(), application.getAfterSaleNo(), application.getOrderId(),
                order == null ? null : order.getOrderNo(), application.getOrderItemId(), application.getProductId(),
                item == null ? null : item.getProductName(), item == null ? null : item.getPrice(),
                item == null ? null : item.getQuantity(), application.getCustomerId(),
                customer == null ? null : customer.getUsername(), customer == null ? null : customer.getPhone(),
                application.getTitle(), application.getDescription(), decodeImages(application.getImages()),
                application.getStatus(), application.getResultType(), application.getResultRemark(),
                application.getRefundAmount(), application.getReturnTrackingNo(),
                application.getCreateTime(), application.getFinishTime());
    }

    private String encodeImages(List<String> images) {
        try {
            return json.writeValueAsString(images);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法保存售后图片地址", e);
        }
    }

    private List<String> decodeImages(String images) {
        try {
            return json.readValue(images, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法读取售后图片地址", e);
        }
    }
}
