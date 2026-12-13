package com.onlineshop.controller;

import com.onlineshop.entity.Product;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.mapper.ProductMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Agent+ 商家问答：请求协议、真实商品资料、规则回答和参数校验。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AgentChatTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private Product product;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM product_image");
        jdbc.update("DELETE FROM product");
        product = new Product();
        product.setName("不锈钢保温杯 500ml");
        product.setPrice(new BigDecimal("89.00"));
        product.setStock(8);
        product.setReservedStock(2);
        product.setSku("SKU-CUP-500");
        product.setDescription("<p>316不锈钢，保温12小时</p>");
        product.setAttributes("{\"容量\":\"500ml\",\"颜色\":\"黑色\"}");
        product.setStatus(ProductStatus.ON_SALE);
        product.setCreateTime(LocalDateTime.now());
        productMapper.insert(product);
    }

    @Test
    @DisplayName("询问价格和库存时按当前商品资料回答，并返回商品 id")
    void productQuestion() throws Exception {
        mockMvc.perform(post("/api/agent/chat")
                        .header("Authorization", "Bearer group3-agent-key")
                        .header("API-Version", "2026-11-19")
                        .header("Idempotency-Key", java.util.UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"session_id":"s-1","question":"这个杯子多少钱，有货吗？",
                                 "context":{"product_id":"P-%d","history":[{"role":"user","content":"你好"}]}}
                                """.formatted(product.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").isNotEmpty())
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("89.00")))
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("6")))
                .andExpect(jsonPath("$.products", hasItem("P-" + product.getId())));
    }

    @Test
    @DisplayName("售后问题依据现有商城流程回答，不承诺额外服务")
    void afterSaleQuestion() throws Exception {
        ask("售后怎么申请？")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("我的订单")))
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("售后")));
    }

    @Test
    @DisplayName("未明确支持定制时不直接承诺可以刻字")
    void customizationQuestion() throws Exception {
        ask("这个杯子可以刻字吗？")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("不能直接承诺")));
    }

    @Test
    @DisplayName("缺少 session_id 返回 INVALID_PARAMS，未鉴权返回 401")
    void validationAndAuth() throws Exception {
        mockMvc.perform(post("/api/agent/chat")
                        .header("Authorization", "Bearer group3-agent-key")
                        .header("API-Version", "2026-11-19")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"你好\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("session_id"));

        mockMvc.perform(post("/api/agent/chat")
                        .header("API-Version", "2026-11-19")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"s-1\",\"question\":\"你好\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("问答 POST 强制幂等键，同键同请求重放首次回答")
    void idempotentChat() throws Exception {
        String key = java.util.UUID.randomUUID().toString();
        String body = """
                {"session_id":"s-idem","question":"这个杯子多少钱？",
                 "context":{"product_id":"P-%d"}}
                """.formatted(product.getId());

        var first = mockMvc.perform(post("/api/agent/chat")
                        .header("Authorization", "Bearer group3-agent-key")
                        .header("API-Version", "2026-11-19")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        mockMvc.perform(post("/api/agent/chat")
                        .header("Authorization", "Bearer group3-agent-key")
                        .header("API-Version", "2026-11-19")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.is(
                        com.jayway.jsonpath.JsonPath.<String>read(
                                first.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                                "$.answer"))));

        mockMvc.perform(post("/api/agent/chat")
                        .header("Authorization", "Bearer group3-agent-key")
                        .header("API-Version", "2026-11-19")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"session_id":"s-idem","question":"你好"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.Idempotency-Key"));
    }

    private org.springframework.test.web.servlet.ResultActions ask(String question) throws Exception {
        return mockMvc.perform(post("/api/agent/chat")
                .header("Authorization", "Bearer group3-agent-key")
                .header("API-Version", "2026-11-19")
                .header("Idempotency-Key", java.util.UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"session_id":"s-1","question":"%s",
                         "context":{"product_id":"P-%d"}}
                        """.formatted(question, product.getId())));
    }
}
