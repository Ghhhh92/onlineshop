package com.onlineshop.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 智能体交易接口请求结构。外部买家 id 与商城客户 id 分开，避免把平台买家编号误当成本地主键。
 */
public final class AgentRequests {

    private AgentRequests() {
    }

    public record Line(
            @NotBlank(message = "商品 id 不能为空")
            @Size(max = 80, message = "商品 id 过长")
            String id,
            @NotNull(message = "数量不能为空")
            @Min(value = 1, message = "数量至少为 1")
            @Max(value = 999, message = "数量不能超过 999")
            Integer quantity) {
    }

    public record Buyer(
            @Size(max = 100) String id,
            @Size(max = 100) String name,
            @Email(message = "邮箱格式不正确") @Size(max = 150) String email,
            @Size(max = 32) String phone,
            @JsonAlias("customer_id") Long customerId,
            @JsonAlias("address_id") Long addressId) {
    }

    public record CartRequest(@JsonProperty("line_items") @JsonAlias("lineItems") @Valid List<Line> lineItems,
                              @Valid Buyer buyer) {
    }

    public record CheckoutRequest(
            @JsonProperty("line_items") @JsonAlias("lineItems") @Valid List<Line> lineItems,
            @Valid Buyer buyer,
            String currency,
            @JsonProperty("cart_id") @JsonAlias("cartId") String cartId) {
    }

    public record CompleteRequest(@Valid Buyer buyer) {
    }

    public record ChatRequest(
            @JsonProperty("session_id") @JsonAlias("sessionId")
            @NotBlank(message = "session_id 不能为空") @Size(max = 100) String sessionId,
            @NotBlank(message = "question 不能为空") @Size(max = 2000, message = "问题不能超过 2000 字") String question,
            @Valid ChatContext context) {
    }

    public record ChatContext(
            @JsonProperty("product_id") @JsonAlias("productId") String productId,
            @Valid List<ChatMessage> history) {
    }

    public record ChatMessage(@NotBlank String role, @NotBlank @Size(max = 4000) String content) {
    }
}
