package com.onlineshop.service;

import com.onlineshop.common.AgentErrors;
import com.onlineshop.dto.AgentRequests;
import com.onlineshop.dto.AgentStoredLine;
import com.onlineshop.entity.AgentCart;
import com.onlineshop.mapper.AgentCartMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Agent+ 购物车：只保存估算内容，不扣库存、不生成订单。
 */
@Service
@RequiredArgsConstructor
public class AgentCartService {

    private static final String ACTIVE = "active";
    private static final String CANCELED = "canceled";

    private final AgentCartMapper cartMapper;
    private final AgentCatalogService catalog;
    private final AgentJsonService json;
    private final AgentCommerceViews views;

    @Transactional
    public Object create(AgentRequests.CartRequest request) {
        List<AgentStoredLine> lines = resolveLines(request == null ? null : request.lineItems(), false);
        AgentRequests.Buyer buyer = request == null ? null : request.buyer();
        LocalDateTime now = LocalDateTime.now();
        AgentCart cart = new AgentCart();
        cart.setPublicId("cart_" + UUID.randomUUID().toString().replace("-", ""));
        cart.setStatus(ACTIVE);
        cart.setBuyerJson(json.write(buyer));
        cart.setLinesJson(json.write(lines));
        cart.setExpiresAt(now.plusHours(24));
        cart.setCreateTime(now);
        cart.setUpdateTime(now);
        cartMapper.insert(cart);
        return view(cart);
    }

    @Transactional
    public Object get(String id) {
        return view(activeCart(id, false));
    }

    @Transactional
    public Object update(String id, AgentRequests.CartRequest request) {
        AgentCart cart = activeCart(id, true);
        List<AgentStoredLine> lines = resolveLines(request == null ? null : request.lineItems(), true);
        cart.setLinesJson(json.write(lines));
        if (request != null && request.buyer() != null) {
            cart.setBuyerJson(json.write(request.buyer()));
        }
        LocalDateTime now = LocalDateTime.now();
        cart.setExpiresAt(now.plusHours(24));
        cart.setUpdateTime(now);
        cartMapper.updateById(cart);
        return view(cart);
    }

    @Transactional
    public Object cancel(String id) {
        AgentCart cart = cartMapper.selectByPublicIdForUpdate(id);
        if (cart == null || expired(cart)) {
            throw cartNotFound();
        }
        if (ACTIVE.equals(cart.getStatus())) {
            LocalDateTime now = LocalDateTime.now();
            cart.setStatus(CANCELED);
            cart.setCancelTime(now);
            cart.setUpdateTime(now);
            cartMapper.updateById(cart);
        }
        return view(cart);
    }

    /**
     * 供结算创建请求读取购物车行；已取消或过期的购物车不能接手。
     */
    @Transactional
    public List<AgentStoredLine> linesForCheckout(String id) {
        return json.readLines(activeCart(id, false).getLinesJson());
    }

    @Transactional
    public AgentRequests.Buyer buyerForCheckout(String id) {
        return json.readBuyer(activeCart(id, false).getBuyerJson());
    }

    private AgentCart activeCart(String id, boolean forUpdate) {
        AgentCart cart = forUpdate ? cartMapper.selectByPublicIdForUpdate(id)
                : cartMapper.selectByPublicId(id);
        if (cart == null || expired(cart) || !ACTIVE.equals(cart.getStatus())) {
            throw cartNotFound();
        }
        return cart;
    }

    private boolean expired(AgentCart cart) {
        return cart.getExpiresAt() != null && cart.getExpiresAt().isBefore(LocalDateTime.now());
    }

    private List<AgentStoredLine> resolveLines(List<AgentRequests.Line> requested, boolean allowEmpty) {
        if (allowEmpty && (requested == null || requested.isEmpty())) {
            return List.of();
        }
        return catalog.resolve(requested).stream().map(line -> {
            catalog.requirePurchasable(line);
            catalog.requireStock(line, "$.line_items[0].quantity");
            return AgentStoredLine.from(line);
        }).toList();
    }

    private Object view(AgentCart cart) {
        return views.cart(cart.getPublicId(), cart.getStatus(), json.readLines(cart.getLinesJson()),
                json.readBuyer(cart.getBuyerJson()), cart.getExpiresAt());
    }

    private static com.onlineshop.common.AgentException cartNotFound() {
        return AgentErrors.notFound("CART_NOT_FOUND", "购物车不存在、已过期或已取消", "id");
    }
}
