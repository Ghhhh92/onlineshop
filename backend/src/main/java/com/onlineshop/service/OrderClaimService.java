package com.onlineshop.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.common.BizException;
import com.onlineshop.dto.ClaimSummary;
import com.onlineshop.entity.CustomerOrder;
import com.onlineshop.entity.CustomerOrderItem;
import com.onlineshop.mapper.CustomerOrderItemMapper;
import com.onlineshop.mapper.CustomerOrderMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

/**
 * ACP 订单的买家认领：订单级 token 只存哈希，登录后认领到 Web 客户。
 * token 由订单 id + 订单号做 HMAC，服务端可重复计算，不需要保存明文。
 */
@Service
public class OrderClaimService {

    /** 认领链接有效期，团队默认 7 天。 */
    public static final int CLAIM_DAYS = 7;

    private static final String PLACEHOLDER_PHONE = "00000000000";
    private static final String PLACEHOLDER_ADDRESS = "待买家在 Web 商城补充收货地址";

    private final CustomerOrderMapper orderMapper;
    private final CustomerOrderItemMapper itemMapper;
    private final AgentUrls urls;
    private final String secret;

    public OrderClaimService(CustomerOrderMapper orderMapper, CustomerOrderItemMapper itemMapper,
                             AgentUrls urls,
                             @Value("${shop.agent.claim-secret:group3-claim-secret}") String secret) {
        this.orderMapper = orderMapper;
        this.itemMapper = itemMapper;
        this.urls = urls;
        this.secret = secret;
    }

    /**
     * 给订单生成认领 token 哈希和过期时间；已生成过则直接返回。
     */
    @Transactional
    public String issue(Long orderId) {
        CustomerOrder order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(404, "订单不存在");
        }
        String token = token(order);
        if (order.getClaimTokenHash() == null || order.getClaimTokenHash().isBlank()) {
            LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
            order.setClaimTokenHash(hash(token));
            order.setClaimExpiresAt(now.plusDays(CLAIM_DAYS));
            order.setUpdateTime(now);
            orderMapper.updateById(order);
        }
        return token;
    }

    /**
     * 生成订单级认领链接；订单不存在时返回 null。
     */
    public String permalink(Long orderId) {
        CustomerOrder order = orderMapper.selectById(orderId);
        if (order == null) {
            return null;
        }
        return urls.base() + "/claim/" + token(order);
    }

    /**
     * 未登录或登录后查看认领页摘要。
     */
    public ClaimSummary summary(String token, Long viewerCustomerId) {
        CustomerOrder order = findByToken(token, false);
        return summaryOf(order, viewerCustomerId);
    }

    /**
     * 登录后认领订单。token 是主凭证；订单有真实手机号时，额外校验后四位。
     */
    @Transactional
    public ClaimSummary claim(String token, Long customerId, String phoneLast4) {
        if (customerId == null) {
            throw new BizException(401, "请先登录");
        }
        CustomerOrder order = findByToken(token, true);
        if (customerId.equals(order.getCustomerId())) {
            return summaryOf(order, customerId);
        }
        if (order.getClaimedAt() != null) {
            throw new BizException(409, "订单已被其他买家认领");
        }
        if (hasRealPhone(order) && !phoneMatches(order.getReceiverPhone(), phoneLast4)) {
            throw new BizException(400, "手机号后四位不匹配");
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        order.setCustomerId(customerId);
        order.setClaimedAt(now);
        order.setUpdateTime(now);
        orderMapper.updateById(order);
        return summaryOf(order, customerId);
    }

    /**
     * 按 token 查找订单；过期或不存在都按 404 处理。
     */
    public CustomerOrder findByToken(String token, boolean forUpdate) {
        if (token == null || token.isBlank()) {
            throw new BizException(404, "认领链接不存在或已过期");
        }
        CustomerOrder order = orderMapper.selectByClaimTokenHash(hash(token.trim()), forUpdate);
        if (order == null || expired(order)) {
            throw new BizException(404, "认领链接不存在或已过期");
        }
        return order;
    }

    public ClaimSummary summaryOf(CustomerOrder order, Long viewerCustomerId) {
        boolean claimed = order.getClaimedAt() != null;
        boolean owner = viewerCustomerId != null && viewerCustomerId.equals(order.getCustomerId());
        boolean expired = expired(order);
        List<CustomerOrderItem> items = itemMapper.selectByOrderId(order.getId());
        return new ClaimSummary(
                owner ? order.getId() : null,
                order.getOrderNo(),
                order.getStatus().name(),
                order.getStatus().getDesc(),
                order.getTotalAmount(),
                items.size(),
                maskName(order.getReceiverName()),
                maskPhone(order.getReceiverPhone()),
                maskAddress(order.getReceiverAddress()),
                claimed,
                viewerCustomerId != null && !claimed && !expired,
                owner,
                hasRealPhone(order),
                expired
        );
    }

    private boolean expired(CustomerOrder order) {
        return order.getClaimExpiresAt() == null || order.getClaimExpiresAt().isBefore(LocalDateTime.now());
    }

    private static boolean hasRealPhone(CustomerOrder order) {
        return order.getReceiverPhone() != null && !order.getReceiverPhone().isBlank()
                && !PLACEHOLDER_PHONE.equals(order.getReceiverPhone());
    }

    private static boolean phoneMatches(String phone, String last4) {
        if (last4 == null || last4.isBlank() || phone == null || phone.length() < 4) {
            return false;
        }
        return phone.endsWith(last4.trim());
    }

    private static String maskName(String name) {
        if (name == null || name.isBlank()) {
            return "—";
        }
        if (name.length() <= 1) {
            return name + "*";
        }
        return name.charAt(0) + "*".repeat(Math.min(2, name.length() - 1));
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.isBlank() || PLACEHOLDER_PHONE.equals(phone)) {
            return "待补充";
        }
        if (phone.length() <= 4) {
            return "****";
        }
        return phone.substring(0, Math.min(3, phone.length() - 4)) + "****" + phone.substring(phone.length() - 4);
    }

    private static String maskAddress(String address) {
        if (address == null || address.isBlank() || PLACEHOLDER_ADDRESS.equals(address)) {
            return "待补充";
        }
        return address.length() <= 6 ? address.charAt(0) + "***" : address.substring(0, 6) + "***";
    }

    private String token(CustomerOrder order) {
        String payload = order.getId() + ":" + order.getOrderNo();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("认领 token 生成失败", e);
        }
    }

    private static String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("认领 token 哈希失败", e);
        }
    }
}
