package com.onlineshop.service;

import com.onlineshop.common.AgentErrors;
import com.onlineshop.dto.AgentRequests;
import com.onlineshop.entity.Customer;
import com.onlineshop.mapper.CustomerMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;

/**
 * 智能体买家与原商城客户账户的映射。
 */
@Service
@RequiredArgsConstructor
public class AgentBuyerService {

    private final CustomerMapper customerMapper;
    private final PasswordEncoder passwordEncoder;
    private final SecureRandom random = new SecureRandom();

    public Customer resolve(AgentRequests.Buyer buyer) {
        if (buyer != null && buyer.customerId() != null) {
            Customer customer = customerMapper.selectById(buyer.customerId());
            if (customer == null) {
                throw AgentErrors.invalidParams("buyer.customer_id", "指定的商城客户不存在");
            }
            return customer;
        }

        String externalKey = externalKey(buyer);
        String username = "agent_" + sha256(externalKey).substring(0, 32);
        Customer existing = customerMapper.selectByUsername(username);
        if (existing != null) {
            return existing;
        }

        Customer customer = new Customer();
        customer.setUsername(username);
        customer.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        String phone = buyer == null ? null : trimToNull(buyer.phone());
        customer.setPhone(phone == null ? "00000000000" : phone);
        customer.setDefaultLocation("智能体订单");
        customer.setCreateTime(LocalDateTime.now());
        try {
            customerMapper.insert(customer);
            return customer;
        } catch (org.springframework.dao.DuplicateKeyException e) {
            Customer raced = customerMapper.selectByUsername(username);
            if (raced != null) {
                return raced;
            }
            throw e;
        }
    }

    public String displayName(AgentRequests.Buyer buyer, Customer customer) {
        if (buyer != null && buyer.name() != null && !buyer.name().isBlank()) {
            return buyer.name().trim();
        }
        return "智能体买家";
    }

    public String phone(AgentRequests.Buyer buyer, Customer customer) {
        if (buyer != null && buyer.phone() != null && !buyer.phone().isBlank()) {
            return buyer.phone().trim();
        }
        return customer.getPhone();
    }

    private String externalKey(AgentRequests.Buyer buyer) {
        if (buyer == null) {
            return "shared-guest";
        }
        if (buyer.id() != null && !buyer.id().isBlank()) {
            return "id:" + buyer.id().trim();
        }
        if (buyer.email() != null && !buyer.email().isBlank()) {
            return "email:" + buyer.email().trim().toLowerCase();
        }
        if (buyer.phone() != null && !buyer.phone().isBlank()) {
            return "phone:" + buyer.phone().trim();
        }
        if (buyer.name() != null && !buyer.name().isBlank()) {
            return "name:" + buyer.name().trim();
        }
        return "shared-guest";
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
