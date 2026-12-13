package com.onlineshop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onlineshop.config.ShopProperties;
import com.onlineshop.dto.AgentRequests;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 国产模型调用。密钥仅通过配置环境变量注入；无密钥、超时或服务异常时返回 null，由检索回答兜底。
 */
@Slf4j
@Service
public class DeepSeekChatClient {

    private final ShopProperties.Chat config;
    private final ObjectMapper objectMapper;
    private final RestClient client;

    public DeepSeekChatClient(ShopProperties properties, ObjectMapper objectMapper) {
        this.config = properties.chat();
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.min(config.timeoutMs(), 3000)));
        factory.setReadTimeout(Duration.ofMillis(config.timeoutMs()));
        this.client = RestClient.builder()
                .baseUrl(config.baseUrl())
                .requestFactory(factory)
                .build();
    }

    public String chat(String question, List<AgentRequests.ChatMessage> history, String productContext) {
        if (config.deepseekApiKey() == null || config.deepseekApiKey().isBlank()) {
            return null;
        }
        try {
            List<Map<String, String>> messages = new ArrayList<>();
            messages.add(Map.of("role", "system", "content",
                    "你是商城商家导购。只能依据提供的真实商品资料和商城规则回答，不得编造价格、库存、材质、"
                            + "发货时效、定制能力或售后承诺。回答简洁，使用中文；资料不足时明确说明并建议向商家确认。\n"
                            + productContext));
            history.stream().limit(6).forEach(message -> {
                String role = "assistant".equalsIgnoreCase(message.role()) ? "assistant" : "user";
                messages.add(Map.of("role", role, "content", message.content()));
            });
            messages.add(Map.of("role", "user", "content", question));

            String response = client.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + config.deepseekApiKey())
                    .header("Content-Type", "application/json")
                    .body(Map.of("model", config.model(), "messages", messages,
                            "temperature", 0.2, "max_tokens", 600, "stream", false))
                    .retrieve()
                    .body(String.class);
            JsonNode root = objectMapper.readTree(response);
            String answer = root.path("choices").path(0).path("message").path("content").asText("");
            return answer.isBlank() ? null : answer.trim();
        } catch (Exception e) {
            log.warn("商家问答模型调用失败，已使用商品资料检索回答：{}", e.getClass().getSimpleName());
            return null;
        }
    }
}
