package com.onlineshop.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 迭代 6 回归：POST 幂等键校验、重放不重复产生副作用、失败请求不占用幂等键。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AgentIdempotencyTest {

    private static final String AUTH = "Bearer group3-agent-key";
    private static final String VERSION = "2026-11-19";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ProductMapper productMapper;
    @Autowired private JdbcTemplate jdbc;

    private Product product;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM agent_idempotency");
        jdbc.update("DELETE FROM agent_checkout_session");
        jdbc.update("DELETE FROM agent_cart");
        jdbc.update("DELETE FROM order_refund");
        jdbc.update("DELETE FROM order_payment");
        jdbc.update("DELETE FROM order_logistics_node");
        jdbc.update("DELETE FROM after_sale");
        jdbc.update("DELETE FROM customer_order_item");
        jdbc.update("DELETE FROM customer_order");
        jdbc.update("DELETE FROM customer_address");
        jdbc.update("DELETE FROM customer_cart");
        jdbc.update("DELETE FROM customer_favorite");
        jdbc.update("DELETE FROM purchase_intent");
        jdbc.update("DELETE FROM customer");
        jdbc.update("DELETE FROM product_image");
        jdbc.update("DELETE FROM product");
        product = product("幂等测试商品", "30.00", 5, "SKU-IDEM-1");
    }

    @Test
    @DisplayName("Idempotency-Key 为空白或超过 255 字符被拒绝，255 字符可通过并可重放")
    void keyValidationAndBoundary() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":1}]}";
        postWithKey("/carts", body, "   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.Idempotency-Key"));
        postWithKey("/carts", body, "K".repeat(256))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.Idempotency-Key"));

        String maxKey = "K".repeat(255);
        MvcResult first = postWithKey("/carts", body, maxKey)
                .andExpect(status().isCreated())
                .andReturn();
        postWithKey("/carts", body, maxKey)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(idOf(first)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_cart", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("结算完成重放不重复下单、不重复扣库存，返回同一订单对象")
    void completeReplayHasNoRepeatedSideEffects() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":2}],"
                + "\"buyer\":{\"id\":\"idem-buyer\",\"phone\":\"13800000000\"}}";
        String sessionId = idOf(postWithKey("/checkout_sessions", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());

        String completePath = "/checkout_sessions/" + sessionId + "/complete";
        String key = UUID.randomUUID().toString();
        MvcResult first = postWithKey(completePath, "{}", key)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"))
                .andReturn();
        String orderId = objectMapper.readTree(first.getResponse().getContentAsString())
                .path("order").path("id").asText();
        assertThat(stockOf()).isEqualTo(3);

        postWithKey(completePath, "{}", key)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.order.id").value(orderId));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer_order", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer_order_item", Integer.class)).isEqualTo(1);
        assertThat(stockOf()).isEqualTo(3);
    }

    @Test
    @DisplayName("同一幂等键重放更新请求时返回首次响应，不再执行新请求体")
    void updateReplayReturnsFirstResponse() throws Exception {
        String createBody = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":1}]}";
        String sessionId = idOf(postWithKey("/checkout_sessions", createBody, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());

        String updatePath = "/checkout_sessions/" + sessionId;
        String updateKey = UUID.randomUUID().toString();
        String firstUpdate = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":2}]}";
        String secondUpdate = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":3}]}";
        postWithKey(updatePath, firstUpdate, updateKey)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.line_items[0].quantity").value(2));

        postWithKey(updatePath, secondUpdate, updateKey)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.line_items[0].quantity").value(2));

        mockMvc.perform(get("/checkout_sessions/{id}", sessionId)
                        .header("Authorization", AUTH).header("API-Version", VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.line_items[0].quantity").value(2))
                .andExpect(jsonPath("$.totals[?(@.label=='total')].amount").value(6000));
    }

    @Test
    @DisplayName("失败请求不消耗幂等键：库存不足回滚后可复用同一 key 重试成功")
    void failedRequestDoesNotConsumeKey() throws Exception {
        jdbc.update("UPDATE product SET stock = 1 WHERE id = ?", product.getId());
        refreshProductCache();
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":2}],"
                + "\"buyer\":{\"id\":\"retry-buyer\",\"phone\":\"13800000000\"}}";
        String sessionId = idOf(postWithKey("/checkout_sessions", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());

        String key = UUID.randomUUID().toString();
        String completePath = "/checkout_sessions/" + sessionId + "/complete";
        postWithKey(completePath, "{}", key)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STOCK_NOT_ENOUGH"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_idempotency WHERE idem_key = ?",
                Integer.class, key)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer_order", Integer.class)).isZero();

        jdbc.update("UPDATE product SET stock = 2 WHERE id = ?", product.getId());
        refreshProductCache();
        postWithKey(completePath, "{}", key)
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Idempotent-Replayed"))
                .andExpect(jsonPath("$.status").value("completed"));
        assertThat(stockOf()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_idempotency WHERE idem_key = ?",
                Integer.class, key)).isEqualTo(1);
    }

    @Test
    @DisplayName("购物车取消重放返回 200 原响应，不因二次取消报 405")
    void cancelReplayIsStable() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":1}]}";
        String cartId = idOf(postWithKey("/carts", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());
        String cancelPath = "/carts/" + cartId + "/cancel";
        String cancelKey = UUID.randomUUID().toString();

        postWithKey(cancelPath, "{}", cancelKey)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("canceled"));
        postWithKey(cancelPath, "{}", cancelKey)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.status").value("canceled"));
        mockMvc.perform(get("/carts/{id}", cartId)
                        .header("Authorization", AUTH).header("API-Version", VERSION))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_idempotency WHERE idem_key = ?",
                Integer.class, cancelKey)).isEqualTo(1);
    }

    private ResultActions postWithKey(String path, String body, String key) throws Exception {
        return mockMvc.perform(post(path)
                .header("Authorization", AUTH)
                .header("API-Version", VERSION)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String idOf(MvcResult result) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.path("id").asText();
    }

    /**
     * 测试事务内 MyBatis 一级缓存不会感知 JdbcTemplate 的直连更新；用一次 update 刷掉缓存。
     */
    private void refreshProductCache() {
        Product current = productMapper.selectById(product.getId());
        current.setStock(jdbc.queryForObject("SELECT stock FROM product WHERE id = ?",
                Integer.class, product.getId()));
        productMapper.updateById(current);
    }

    private int stockOf() {
        return jdbc.queryForObject("SELECT stock FROM product WHERE id = ?", Integer.class, product.getId());
    }

    private Product product(String name, String price, int stock, String sku) {
        Product item = new Product();
        item.setName(name);
        item.setPrice(new BigDecimal(price));
        item.setStock(stock);
        item.setReservedStock(0);
        item.setSku(sku);
        item.setStatus(ProductStatus.ON_SALE);
        item.setCreateTime(LocalDateTime.now());
        productMapper.insert(item);
        return item;
    }
}
