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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Agent+ 阶段 2/3：购物车、结算、幂等、库存与原商城订单落库。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AgentCommerceIntegrationTest {

    private static final String AUTH = "Bearer group3-agent-key";
    private static final String VERSION = "2026-11-19";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.onlineshop.service.OrderService orderService;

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
        product = product("保温杯", "89.00", 5, 0, "SKU-CUP-500");
    }

    @Test
    @DisplayName("购物车创建、检索、全量更新、取消及取消后 404")
    void cartLifecycle() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":2}],"
                + "\"buyer\":{\"email\":\"buyer@example.com\"}}";
        MvcResult created = postJson("/carts", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("CNY"))
                .andExpect(jsonPath("$.line_items[0].quantity").value(2))
                .andExpect(jsonPath("$.totals[?(@.type=='total')].amount").value(17800))
                .andReturn();
        String cartId = id(created);

        mockMvc.perform(get("/carts/{id}", cartId).header("Authorization", AUTH).header("API-Version", VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cartId));

        mockMvc.perform(put("/carts/{id}", cartId)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"line_items\":[{\"id\":\"SKU-CUP-500\",\"quantity\":1}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.line_items[0].quantity").value(1))
                .andExpect(jsonPath("$.totals[?(@.type=='total')].amount").value(8900));

        String cancelPath = "/carts/" + cartId + "/cancel";
        mockMvc.perform(post(cancelPath)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("canceled"));

        mockMvc.perform(get("/carts/{id}", cartId).header("Authorization", AUTH).header("API-Version", VERSION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CART_NOT_FOUND"));
    }

    @Test
    @DisplayName("创建购物车必须幂等，缺少 Idempotency-Key 返回 INVALID_PARAMS")
    void cartIdempotency() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":1}]}";
        mockMvc.perform(post("/carts").header("Authorization", AUTH).header("API-Version", VERSION)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.Idempotency-Key"));

        String key = UUID.randomUUID().toString();
        MvcResult first = postJson("/carts", body, key).andExpect(status().isCreated()).andReturn();
        postJson("/carts", body, key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(id(first)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_cart", Integer.class)).isEqualTo(1);

        postJson("/carts", body.replace("\"quantity\":1", "\"quantity\":2"), key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(id(first)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM agent_cart", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("从购物车创建结算，更新数量后完成，生成原商城订单并预占库存")
    void checkoutFullFlow() throws Exception {
        String cartBody = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":2}],"
                + "\"buyer\":{\"id\":\"platform-buyer-1\",\"name\":\"顾客\",\"phone\":\"13800000000\"}}";
        String cartId = id(postJson("/carts", cartBody, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());

        String createBody = "{\"cart_id\":\"" + cartId + "\",\"currency\":\"CNY\"}";
        MvcResult created = postJson("/checkout_sessions", createBody, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("in_progress"))
                .andExpect(jsonPath("$.totals[?(@.label=='total')].amount").value(17800))
                .andReturn();
        String sessionId = id(created);

        mockMvc.perform(post("/checkout_sessions/{id}", sessionId)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":3}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.line_items[0].quantity").value(3))
                .andExpect(jsonPath("$.totals[?(@.label=='total')].amount").value(26700));

        String completePath = "/checkout_sessions/" + sessionId + "/complete";
        String completeKey = UUID.randomUUID().toString();
        String completeBody = "{\"buyer\":{\"id\":\"platform-buyer-1\",\"name\":\"顾客\",\"phone\":\"13800000000\"}}";
        MvcResult completed = mockMvc.perform(post(completePath)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", completeKey)
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.order.id").isNotEmpty())
                .andExpect(jsonPath("$.order.checkout_session_id").value(sessionId))
                .andExpect(jsonPath("$.order.permalink_url").isNotEmpty())
                .andReturn();
        String orderId = objectMapper.readTree(completed.getResponse().getContentAsString())
                .path("order").path("id").asText();

        mockMvc.perform(post(completePath)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", completeKey)
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.order.id").value(orderId));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer_order", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM customer_order", String.class)).isEqualTo("UNPAID");
        assertThat(jdbc.queryForObject("SELECT source FROM customer_order", String.class)).isEqualTo("AGENT");
        assertThat(jdbc.queryForObject("SELECT stock FROM product WHERE id = ?",
                Integer.class, product.getId())).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT reserved_stock FROM product WHERE id = ?",
                Integer.class, product.getId())).isZero();
        assertThat(jdbc.queryForObject("SELECT quantity FROM customer_order_item", Integer.class)).isEqualTo(3);

        mockMvc.perform(post("/checkout_sessions/{id}/cancel", sessionId)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("库存不足返回 STOCK_NOT_ENOUGH，且不生成订单")
    void insufficientStock() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":9}]}";
        String sessionId = id(postJson("/checkout_sessions", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());

        mockMvc.perform(post("/checkout_sessions/{id}/complete", sessionId)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("invalid_request"))
                .andExpect(jsonPath("$.code").value("STOCK_NOT_ENOUGH"))
                .andExpect(jsonPath("$.param").value("$.line_items[0].quantity"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer_order", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM agent_checkout_session", String.class))
                .isEqualTo("in_progress");
    }

    @Test
    @DisplayName("不存在的商品和结算会话返回协议 404 错误码")
    void notFoundErrors() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-99999999\",\"quantity\":1}]}";
        postJson("/checkout_sessions", body, UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));

        mockMvc.perform(get("/checkout_sessions/{id}", "cs_missing")
                        .header("Authorization", AUTH).header("API-Version", VERSION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
    }

    @Test
    @DisplayName("ACP 订单超时直接回补 stock，不释放 Web 的 reserved_stock")
    void acpTimeoutRestocksDirectStock() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":2}],"
                + "\"buyer\":{\"id\":\"timeout-buyer\",\"phone\":\"13800000000\"}}";
        String sessionId = id(postJson("/checkout_sessions", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());
        MvcResult completed = mockMvc.perform(post("/checkout_sessions/{id}/complete", sessionId)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andReturn();
        long orderId = objectMapper.readTree(completed.getResponse().getContentAsString())
                .path("order").path("id").asLong();

        assertThat(jdbc.queryForObject("SELECT stock FROM product WHERE id = ?",
                Integer.class, product.getId())).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT reserved_stock FROM product WHERE id = ?",
                Integer.class, product.getId())).isZero();

        jdbc.update("UPDATE customer_order SET create_time = ? WHERE id = ?",
                LocalDateTime.now().minusHours(25), orderId);
        assertThat(orderService.cancelTimeoutOrders()).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT status FROM customer_order WHERE id = ?",
                String.class, orderId)).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT stock FROM product WHERE id = ?",
                Integer.class, product.getId())).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT reserved_stock FROM product WHERE id = ?",
                Integer.class, product.getId())).isZero();
    }

    @Test
    @DisplayName("ACP 订单凭 permalink 认领，补地址前禁止发货，补地址后可以发货")
    void acpClaimAndAddressFlow() throws Exception {
        MockHttpSession customer = register("claimuser", "13800000001");
        MockHttpSession seller = sellerLogin();

        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":2}],"
                + "\"buyer\":{\"id\":\"claim-buyer\",\"name\":\"顾客\",\"phone\":\"13800000000\"}}";
        String sessionId = id(postJson("/checkout_sessions", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());
        MvcResult completed = mockMvc.perform(post("/checkout_sessions/{id}/complete", sessionId)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.permalink_url").isNotEmpty())
                .andReturn();
        JsonNode orderNode = objectMapper.readTree(completed.getResponse().getContentAsString()).path("order");
        long orderId = orderNode.path("id").asLong();
        String permalink = orderNode.path("permalink_url").asText();
        String token = permalink.substring(permalink.lastIndexOf('/') + 1);

        mockMvc.perform(get("/api/claim/{token}", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.claimed").value(false))
                .andExpect(jsonPath("$.data.canClaim").value(false));

        mockMvc.perform(post("/api/claim/{token}", token).session(customer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phoneLast4\":\"0000\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canOperate").value(true))
                .andExpect(jsonPath("$.data.orderId").value(orderId));

        MvcResult payment = mockMvc.perform(post("/api/customer/order/{id}/payment", orderId)
                        .session(customer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"ALIPAY\"}"))
                .andExpect(status().isOk()).andReturn();
        String paymentNo = objectMapper.readTree(payment.getResponse().getContentAsString())
                .path("data").path("paymentNo").asText();
        mockMvc.perform(post("/api/customer/order/{id}/payment/confirm", orderId)
                        .session(customer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentNo\":\"" + paymentNo + "\",\"success\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"));

        mockMvc.perform(post("/api/seller/order/{id}/confirm", orderId).session(seller))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/seller/order/{id}/prepare", orderId).session(seller))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/seller/order/{id}/ship", orderId).session(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"logisticsCompany\":\"顺丰\",\"trackingNo\":\"SF-CLAIM\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请先补充收货地址再发货"));

        mockMvc.perform(post("/api/customer/order/{id}/address", orderId).session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"receiverName":"张三","phone":"13800000001","region":"浙江杭州",
                                 "detail":"浙江工商大学"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.receiverAddress").value("浙江杭州 浙江工商大学"));

        mockMvc.perform(post("/api/seller/order/{id}/ship", orderId).session(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"logisticsCompany\":\"顺丰\",\"trackingNo\":\"SF-CLAIM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SHIPPED"));
    }

    @Test
    @DisplayName("不同幂等键重复完成同一结算会话，返回 ORDER_ALREADY_EXISTS 和原订单对象")
    void completeTwiceReturnsOrderObject() throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":1}],"
                + "\"buyer\":{\"id\":\"twice-buyer\",\"phone\":\"13800000000\"}}";
        String sessionId = id(postJson("/checkout_sessions", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated()).andReturn());
        MvcResult first = mockMvc.perform(post("/checkout_sessions/{id}/complete", sessionId)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andReturn();
        String orderId = objectMapper.readTree(first.getResponse().getContentAsString())
                .path("order").path("id").asText();

        mockMvc.perform(post("/checkout_sessions/{id}/complete", sessionId)
                        .header("Authorization", AUTH).header("API-Version", VERSION)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.order.id").value(orderId))
                .andExpect(jsonPath("$.order.checkout_session_id").value(sessionId))
                .andExpect(jsonPath("$.order.permalink_url").isNotEmpty());
    }

    private MockHttpSession register(String username, String phone) throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/customer/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"abc12345\","
                                + "\"phone\":\"" + phone + "\",\"defaultLocation\":\"食堂\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    private MockHttpSession sellerLogin() throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/seller/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    private org.springframework.test.web.servlet.ResultActions postJson(String path, String body, String key)
            throws Exception {
        return mockMvc.perform(post(path)
                .header("Authorization", AUTH)
                .header("API-Version", VERSION)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String id(MvcResult result) throws Exception {
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.path("id").asText();
    }

    private Product product(String name, String price, int stock, int reserved, String sku) {
        Product product = new Product();
        product.setName(name);
        product.setPrice(new BigDecimal(price));
        product.setStock(stock);
        product.setReservedStock(reserved);
        product.setSku(sku);
        product.setDescription("316不锈钢，保温12小时");
        product.setStatus(ProductStatus.ON_SALE);
        product.setCreateTime(LocalDateTime.now());
        productMapper.insert(product);
        return product;
    }
}
