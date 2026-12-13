package com.onlineshop.dto;

import java.util.List;

/**
 * 商家智能体回答；products 为本次回答引用的商品 id。
 */
public record AgentChatResponse(String answer, List<String> products) {
}
