package com.onlineshop.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onlineshop.auth.CustomerSession;
import com.onlineshop.entity.Customer;
import com.onlineshop.entity.Product;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.mapper.CustomerMapper;
import com.onlineshop.mapper.ProductMapper;
import com.onlineshop.service.OrderService;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 迭代 6 回归：ACP 订单直扣库存、取消/超时回补、确认收货不重复扣减，以及与 Web 预占库存的边界。
 * <p>
 * 注意：本类只新增测试，不改动主线 OrderService / Agent* / V13。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AgentStockRegressionTest {

    private static final String AUTH = "Bearer group3-agent-key";
    private static final String VERSION = "2026-11-19";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ProductMapper productMapper;
    @Autowired private CustomerMapper customerMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private OrderService orderService;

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
        product = product("回归保温杯", "89.00", 5, 0, "SKU-REG-CUP");
    }

    @Test
    @DisplayName("ACP 直扣按 stock 口径校验，不被 Web 预占量阻塞，且不改动 reserved_stock")
    void acpDeductsStockDirectlyAndIgnoresReservedStock() throws Exception {
        Product reserved = product("已被 Web 预占的商品", "20.00", 5, 4, "SKU-REG-RESERVED");

        String sessionId = createSession("[{\"id\":\"P-" + reserved.getId() + "\",\"quantity\":5}]");
        complete(sessionId, UUID.randomUUID().toString(), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"));

        assertThat(stockOf(reserved.getId())).isZero();
        assertThat(reservedStockOf(reserved.getId())).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT source FROM customer_order", String.class))
                .isEqualTo("AGENT");
        assertThat(jdbc.queryForObject("SELECT status FROM customer_order", String.class))
                .isEqualTo("UNPAID");
        assertThat(jdbc.queryForObject("SELECT quantity FROM customer_order_item", Integer.class))
                .isEqualTo(5);
    }

    @Test
    @DisplayName("多商品 ACP 结算中任一商品库存不足时整单回滚：不生成订单、不扣第一件库存")
    void multiLineCompleteRollsBackAtomically() throws Exception {
        Product enough = product("库存充足", "10.00", 5, 0, "SKU-REG-ENOUGH");
        Product shortOne = product("库存不足", "10.00", 1, 0, "SKU-REG-SHORT");

        String body = "[{\"id\":\"P-" + enough.getId() + "\",\"quantity\":2},"
                + "{\"id\":\"P-" + shortOne.getId() + "\",\"quantity\":3}]";
        String sessionId = createSession(body);

        complete(sessionId, UUID.randomUUID().toString(), "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STOCK_NOT_ENOUGH"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer_order", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer_order_item", Integer.class)).isZero();
        assertThat(stockOf(enough.getId())).isEqualTo(5);
        assertThat(stockOf(shortOne.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM agent_checkout_session WHERE public_id = ?",
                String.class, sessionId)).isEqualTo("in_progress");
    }

    @Test
    @DisplayName("ACP 订单从完成、支付、发货到确认收货，库存只在 complete 时扣一次")
    void acpConfirmReceiptDoesNotDeductStockTwice() throws Exception {
        MockHttpSession customer = customerSession();
        MockHttpSession seller = sellerLogin();

        JsonNode order = completeOrder("{\"id\":\"platform-buyer\",\"name\":\"顾客\",\"phone\":\"13800000000\"}", 2);
        long orderId = order.path("id").asLong();
        assertThat(stockOf(product.getId())).isEqualTo(3);

        mockMvc.perform(post("/api/claim/{token}", claimTokenOf(order)).session(customer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phoneLast4\":\"0000\"}"))
                .andExpect(status().isOk());

        payAndConfirm(orderId, customer);
        mockMvc.perform(post("/api/seller/order/{id}/confirm", orderId).session(seller))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/seller/order/{id}/prepare", orderId).session(seller))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/customer/order/{id}/address", orderId).session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"receiverName\":\"张三\",\"phone\":\"13800000000\","
                                + "\"region\":\"浙江杭州\",\"detail\":\"浙江工商大学\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/seller/order/{id}/ship", orderId).session(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"logisticsCompany\":\"顺丰\",\"trackingNo\":\"SF-REG\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SHIPPED"));

        mockMvc.perform(post("/api/customer/order/{id}/confirm-receipt", orderId).session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        assertThat(stockOf(product.getId())).isEqualTo(3);
        assertThat(reservedStockOf(product.getId())).isZero();
    }

    @Test
    @DisplayName("ACP 订单发货前买家取消：直接回补 stock，且重复取消不会多次回补")
    void acpCustomerCancelRestocksDirectStockOnce() throws Exception {
        MockHttpSession customer = customerSession();
        JsonNode order = completeOrder("{\"id\":\"cancel-buyer\",\"name\":\"顾客\",\"phone\":\"13800000000\"}", 2);
        long orderId = order.path("id").asLong();
        assertThat(stockOf(product.getId())).isEqualTo(3);

        mockMvc.perform(post("/api/claim/{token}", claimTokenOf(order)).session(customer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phoneLast4\":\"0000\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/customer/order/{id}/cancel", orderId).session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));
        assertThat(stockOf(product.getId())).isEqualTo(5);
        assertThat(reservedStockOf(product.getId())).isZero();

        mockMvc.perform(post("/api/customer/order/{id}/cancel", orderId).session(customer))
                .andExpect(status().isBadRequest());
        assertThat(stockOf(product.getId())).isEqualTo(5);
    }

    @Test
    @DisplayName("超时任务只取消超时未支付的 ACP 订单，回补一次 stock；重复执行不重复回补")
    void acpTimeoutRestocksOnlyExpiredUnpaidOrdersAndIsIdempotent() throws Exception {
        long expiredOrderId = completeOrder("{\"id\":\"timeout-a\",\"phone\":\"13800000000\"}", 2).path("id").asLong();
        long freshOrderId = completeOrder("{\"id\":\"timeout-b\",\"phone\":\"13800000001\"}", 1).path("id").asLong();
        long paidOrderId = completeOrder("{\"id\":\"timeout-c\",\"phone\":\"13800000002\"}", 1).path("id").asLong();

        jdbc.update("UPDATE customer_order SET create_time = ? WHERE id IN (?, ?)",
                LocalDateTime.now().minusHours(25), expiredOrderId, paidOrderId);
        jdbc.update("UPDATE customer_order SET status = 'PAID', pay_time = ? WHERE id = ?",
                LocalDateTime.now(), paidOrderId);
        assertThat(stockOf(product.getId())).isEqualTo(1);

        assertThat(orderService.cancelTimeoutOrders()).isEqualTo(1);
        assertThat(orderStatus(expiredOrderId)).isEqualTo("CANCELED");
        assertThat(orderStatus(freshOrderId)).isEqualTo("UNPAID");
        assertThat(orderStatus(paidOrderId)).isEqualTo("PAID");
        assertThat(stockOf(product.getId())).isEqualTo(3);
        assertThat(reservedStockOf(product.getId())).isZero();

        assertThat(orderService.cancelTimeoutOrders()).isZero();
        assertThat(stockOf(product.getId())).isEqualTo(3);
        assertThat(orderStatus(freshOrderId)).isEqualTo("UNPAID");
        assertThat(orderStatus(paidOrderId)).isEqualTo("PAID");
    }

    @Test
    @DisplayName("Web 订单超时仍走预占口径：只释放 reserved_stock，不改动 stock")
    void webOrderTimeoutStillReleasesReservationOnly() {
        Customer customer = createCustomer();
        jdbc.update("INSERT INTO customer_address (customer_id, receiver_name, phone, region, detail, "
                        + "is_default, create_time, update_time) VALUES (?, '张三', '13800000000', '浙江杭州', "
                        + "'浙江工商大学', TRUE, ?, ?)",
                customer.getId(), LocalDateTime.now(), LocalDateTime.now());

        long orderId = orderService.place(customer.getId(),
                List.of(new com.onlineshop.dto.OrderLine(product.getId(), 2)), null).id();
        assertThat(stockOf(product.getId())).isEqualTo(5);
        assertThat(reservedStockOf(product.getId())).isEqualTo(2);

        jdbc.update("UPDATE customer_order SET create_time = ? WHERE id = ?",
                LocalDateTime.now().minusHours(25), orderId);
        assertThat(orderService.cancelTimeoutOrders()).isEqualTo(1);

        assertThat(orderStatus(orderId)).isEqualTo("CANCELED");
        assertThat(stockOf(product.getId())).isEqualTo(5);
        assertThat(reservedStockOf(product.getId())).isZero();
    }

    private String createSession(String linesJson) throws Exception {
        String body = "{\"line_items\":" + linesJson + "}";
        MvcResult created = postJson("/checkout_sessions", body, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(created.getResponse().getContentAsString()).path("id").asText();
    }

    private ResultActions complete(String sessionId, String key, String body) throws Exception {
        return postJson("/checkout_sessions/" + sessionId + "/complete", body, key);
    }

    private JsonNode completeOrder(String buyerJson, int quantity) throws Exception {
        String body = "{\"line_items\":[{\"id\":\"P-" + product.getId() + "\",\"quantity\":" + quantity + "}],"
                + "\"buyer\":" + buyerJson + "}";
        String sessionId = createSession(extractLineItems(body));
        MvcResult completed = complete(sessionId, UUID.randomUUID().toString(), "{}")
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(completed.getResponse().getContentAsString()).path("order");
    }

    private String extractLineItems(String body) throws Exception {
        JsonNode lineItems = objectMapper.readTree(body).path("line_items");
        return objectMapper.writeValueAsString(lineItems);
    }

    private String claimTokenOf(JsonNode order) {
        String permalink = order.path("permalink_url").asText();
        return permalink.substring(permalink.lastIndexOf('/') + 1);
    }

    private void payAndConfirm(long orderId, MockHttpSession customer) throws Exception {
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
    }

    private ResultActions postJson(String path, String body, String key) throws Exception {
        return mockMvc.perform(post(path)
                .header("Authorization", AUTH)
                .header("API-Version", VERSION)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private MockHttpSession customerSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CustomerSession.CUSTOMER_ID, createCustomer().getId());
        return session;
    }

    private Customer createCustomer() {
        Customer customer = new Customer();
        customer.setUsername("stock_" + UUID.randomUUID());
        customer.setPassword(UUID.randomUUID().toString());
        customer.setPhone("13800000000");
        customer.setDefaultLocation("测试地点");
        customer.setCreateTime(LocalDateTime.now());
        customerMapper.insert(customer);
        return customer;
    }

    private MockHttpSession sellerLogin() throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/seller/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    private int stockOf(long productId) {
        return jdbc.queryForObject("SELECT stock FROM product WHERE id = ?", Integer.class, productId);
    }

    private int reservedStockOf(long productId) {
        return jdbc.queryForObject("SELECT reserved_stock FROM product WHERE id = ?", Integer.class, productId);
    }

    private String orderStatus(long orderId) {
        return jdbc.queryForObject("SELECT status FROM customer_order WHERE id = ?", String.class, orderId);
    }

    private Product product(String name, String price, int stock, int reserved, String sku) {
        Product item = new Product();
        item.setName(name);
        item.setPrice(new BigDecimal(price));
        item.setStock(stock);
        item.setReservedStock(reserved);
        item.setSku(sku);
        item.setStatus(ProductStatus.ON_SALE);
        item.setCreateTime(LocalDateTime.now());
        productMapper.insert(item);
        return item;
    }
}
