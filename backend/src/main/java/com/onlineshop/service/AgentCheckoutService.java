package com.onlineshop.service;

import com.onlineshop.common.AgentErrors;
import com.onlineshop.dto.AgentRequests;
import com.onlineshop.dto.AgentStoredLine;
import com.onlineshop.dto.OrderDetail;
import com.onlineshop.dto.OrderLine;
import com.onlineshop.entity.AgentCheckoutSession;
import com.onlineshop.entity.Customer;
import com.onlineshop.mapper.AgentCheckoutSessionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agent+ 结算会话：创建和更新只保存状态，完成时才生成原商城订单并按 direct 口径直接扣减 stock。
 */
@Service
@RequiredArgsConstructor
public class AgentCheckoutService {

    public static final String IN_PROGRESS = "in_progress";
    public static final String COMPLETED = "completed";
    public static final String CANCELED = "canceled";

    private final AgentCheckoutSessionMapper sessionMapper;
    private final AgentCatalogService catalog;
    private final AgentCartService cartService;
    private final AgentBuyerService buyerService;
    private final AgentJsonService json;
    private final AgentCommerceViews views;
    private final OrderService orderService;
    private final OrderClaimService claimService;

    @Transactional
    public Object create(AgentRequests.CheckoutRequest request) {
        if (request == null) {
            throw AgentErrors.invalidParams("body", "请求体不能为空");
        }
        validateCurrency(request.currency());
        BuyerLines resolved = resolve(request.lineItems(), request.cartId(), request.buyer());
        LocalDateTime now = LocalDateTime.now();
        AgentCheckoutSession session = new AgentCheckoutSession();
        session.setPublicId("cs_" + UUID.randomUUID().toString().replace("-", ""));
        session.setStatus(IN_PROGRESS);
        session.setBuyerJson(json.write(resolved.buyer()));
        session.setLinesJson(json.write(resolved.lines()));
        session.setTotalAmount(AgentCommerceViews.total(resolved.lines()));
        session.setCreateTime(now);
        session.setUpdateTime(now);
        sessionMapper.insert(session);
        return view(session);
    }

    @Transactional
    public Object update(String id, AgentRequests.CheckoutRequest request) {
        AgentCheckoutSession session = lockInProgress(id);
        if (request == null) {
            throw AgentErrors.invalidParams("body", "请求体不能为空");
        }
        validateCurrency(request.currency());
        AgentRequests.Buyer buyer = request.buyer() != null
                ? request.buyer() : json.readBuyer(session.getBuyerJson());
        BuyerLines resolved = resolve(request.lineItems(), request.cartId(), buyer);
        session.setBuyerJson(json.write(resolved.buyer()));
        session.setLinesJson(json.write(resolved.lines()));
        session.setTotalAmount(AgentCommerceViews.total(resolved.lines()));
        session.setUpdateTime(LocalDateTime.now());
        sessionMapper.updateById(session);
        return view(session);
    }

    @Transactional
    public Object get(String id) {
        return view(requireSession(id, false));
    }

    @Transactional
    public Object complete(String id, AgentRequests.CompleteRequest request) {
        AgentCheckoutSession session = requireSession(id, true);
        if (COMPLETED.equals(session.getStatus())) {
            throw AgentErrors.conflictWithOrder("ORDER_ALREADY_EXISTS",
                    "该结算会话已经生成订单 " + session.getOrderNo(), "id", orderView(session));
        }
        if (CANCELED.equals(session.getStatus())) {
            throw AgentErrors.methodNotAllowed("已取消的结算会话不能完成");
        }

        AgentRequests.Buyer buyer = request != null && request.buyer() != null
                ? request.buyer() : json.readBuyer(session.getBuyerJson());
        List<AgentStoredLine> storedLines = json.readLines(session.getLinesJson());
        List<AgentRequests.Line> requested = storedLines.stream()
                .map(line -> new AgentRequests.Line(line.id(), line.quantity())).toList();
        List<AgentCatalogService.ResolvedLine> currentLines = catalog.resolve(requested);
        currentLines.forEach(line -> catalog.requireDirectStock(line, "$.line_items[0].quantity"));
        List<AgentStoredLine> lines = currentLines.stream().map(AgentStoredLine::from).toList();

        Customer customer = buyerService.resolve(buyer);
        List<OrderLine> orderLines = lines.stream()
                .map(line -> new OrderLine(line.productId(), line.quantity())).toList();
        OrderDetail order = orderService.placeForAgent(customer.getId(), orderLines,
                buyer == null ? null : buyer.addressId(),
                buyerService.displayName(buyer, customer), buyerService.phone(buyer, customer));
        claimService.issue(order.id());

        LocalDateTime now = LocalDateTime.now();
        session.setStatus(COMPLETED);
        session.setBuyerJson(json.write(buyer));
        session.setLinesJson(json.write(lines));
        session.setTotalAmount(AgentCommerceViews.total(lines));
        session.setCustomerId(customer.getId());
        session.setOrderId(order.id());
        session.setOrderNo(order.orderNo());
        session.setCompleteTime(now);
        session.setUpdateTime(now);
        sessionMapper.updateById(session);
        return view(session);
    }

    @Transactional
    public Object cancel(String id) {
        AgentCheckoutSession session = requireSession(id, true);
        if (COMPLETED.equals(session.getStatus()) || CANCELED.equals(session.getStatus())) {
            throw AgentErrors.methodNotAllowed("已完成或已取消的结算会话不能再次取消");
        }
        LocalDateTime now = LocalDateTime.now();
        session.setStatus(CANCELED);
        session.setCancelTime(now);
        session.setUpdateTime(now);
        sessionMapper.updateById(session);
        return view(session);
    }

    private BuyerLines resolve(List<AgentRequests.Line> lineItems, String cartId,
                               AgentRequests.Buyer requestBuyer) {
        AgentRequests.Buyer buyer = requestBuyer;
        if ((lineItems == null || lineItems.isEmpty()) && cartId != null && !cartId.isBlank()) {
            lineItems = cartService.linesForCheckout(cartId).stream()
                    .map(line -> new AgentRequests.Line(line.id(), line.quantity())).toList();
            if (buyer == null) {
                buyer = cartService.buyerForCheckout(cartId);
            }
        }
        if (lineItems == null || lineItems.isEmpty()) {
            throw AgentErrors.invalidParams("line_items", "请提供商品行或有效的 cart_id");
        }
        List<AgentStoredLine> lines = catalog.resolve(lineItems).stream()
                .map(AgentStoredLine::from).toList();
        return new BuyerLines(buyer, lines);
    }

    private void validateCurrency(String currency) {
        if (currency != null && !currency.isBlank() && !"CNY".equalsIgnoreCase(currency)) {
            throw AgentErrors.invalidParams("currency", "仅支持 CNY");
        }
    }

    private AgentCheckoutSession lockInProgress(String id) {
        AgentCheckoutSession session = requireSession(id, true);
        if (!IN_PROGRESS.equals(session.getStatus())) {
            throw AgentErrors.methodNotAllowed("只有进行中的结算会话可以更新");
        }
        return session;
    }

    private AgentCheckoutSession requireSession(String id, boolean forUpdate) {
        AgentCheckoutSession session = forUpdate
                ? sessionMapper.selectByPublicIdForUpdate(id)
                : sessionMapper.selectByPublicId(id);
        if (session == null) {
            throw AgentErrors.notFound("SESSION_NOT_FOUND", "结算会话不存在", "id");
        }
        return session;
    }

    private Object view(AgentCheckoutSession session) {
        return views.checkout(session.getPublicId(), session.getStatus(),
                json.readLines(session.getLinesJson()), json.readBuyer(session.getBuyerJson()),
                session.getOrderId(), session.getOrderNo(), session.getPublicId());
    }

    /**
     * 已完成的结算会话对应的订单对象：协议要求 {id, checkout_session_id, permalink_url}。
     */
    private Map<String, Object> orderView(AgentCheckoutSession session) {
        Map<String, Object> order = new LinkedHashMap<>();
        order.put("id", String.valueOf(session.getOrderId()));
        order.put("checkout_session_id", session.getPublicId());
        order.put("permalink_url", claimService.permalink(session.getOrderId()));
        return order;
    }

    private record BuyerLines(AgentRequests.Buyer buyer, List<AgentStoredLine> lines) {
    }
}
