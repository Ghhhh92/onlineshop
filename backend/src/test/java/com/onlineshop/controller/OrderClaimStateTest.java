package com.onlineshop.controller;

import com.onlineshop.auth.CustomerSession;
import com.onlineshop.dto.OrderDetail;
import com.onlineshop.dto.OrderLine;
import com.onlineshop.entity.Customer;
import com.onlineshop.entity.CustomerOrder;
import com.onlineshop.entity.Product;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.mapper.CustomerMapper;
import com.onlineshop.mapper.CustomerOrderMapper;
import com.onlineshop.mapper.ProductMapper;
import com.onlineshop.service.OrderClaimService;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 迭代 6 回归：订单认领三态（匿名 / 待认领 / 已认领）、手机号后四位校验、
 * token 过期/篡改、认领后订单归属与我的订单可见性。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OrderClaimStateTest {

    private static final String CLAIM_PATH = "/api/claim/{token}";
    private static final String PHONE = "13812345678";
    private static final String SUFFIX = "5678";

    @Autowired private MockMvc mvc;
    @Autowired private ProductMapper products;
    @Autowired private CustomerMapper customers;
    @Autowired private CustomerOrderMapper orders;
    @Autowired private OrderService orderService;
    @Autowired private OrderClaimService claims;
    @Autowired private JdbcTemplate jdbc;

    private Product product;

    @BeforeEach
    void setUp() {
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
        product = new Product();
        product.setName("认领测试商品");
        product.setPrice(new BigDecimal("25.00"));
        product.setStock(10);
        product.setReservedStock(0);
        product.setSku("SKU-CLAIM-1");
        product.setStatus(ProductStatus.ON_SALE);
        product.setCreateTime(LocalDateTime.now());
        products.insert(product);
    }

    @Test
    @DisplayName("匿名查看认领摘要只返回脱敏信息，不能认领，POST 需登录")
    void anonymousSummaryIsMaskedAndCannotClaim() throws Exception {
        IssuedOrder order = createOrder(PHONE, "张三");

        mvc.perform(get(CLAIM_PATH, order.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.claimed").value(false))
                .andExpect(jsonPath("$.data.canClaim").value(false))
                .andExpect(jsonPath("$.data.canOperate").value(false))
                .andExpect(jsonPath("$.data.requiresPhoneLast4").value(true))
                .andExpect(jsonPath("$.data.expired").value(false))
                .andExpect(jsonPath("$.data.orderId").isEmpty())
                .andExpect(jsonPath("$.data.receiverName").value("张*"))
                .andExpect(jsonPath("$.data.receiverPhone").value("138****"))
                .andExpect(jsonPath("$.data.receiverAddress").value("待补充"))
                .andExpect(jsonPath("$.data.status").value("UNPAID"))
                .andExpect(jsonPath("$.data.itemCount").value(1));

        mvc.perform(post(CLAIM_PATH, order.token()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(CLAIM_PATH, "not-a-real-token"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("待认领态：登录前 canClaim=false，登录后校验后四位，认领成功后可重复进入")
    void pendingClaimRequiresLast4AndClaimsOnce() throws Exception {
        IssuedOrder order = createOrder(PHONE, "张三");
        Customer customer = createCustomer();
        MockHttpSession session = sessionOf(customer);

        mvc.perform(get(CLAIM_PATH, order.token()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.claimed").value(false))
                .andExpect(jsonPath("$.data.canClaim").value(true))
                .andExpect(jsonPath("$.data.canOperate").value(false))
                .andExpect(jsonPath("$.data.requiresPhoneLast4").value(true))
                .andExpect(jsonPath("$.data.orderId").isEmpty());

        for (String wrong : List.of("1234", "56789", "567x", "")) {
            mvc.perform(post(CLAIM_PATH, order.token()).session(session)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phoneLast4\":\"" + wrong + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(CLAIM_PATH, order.token()).session(session))
                .andExpect(status().isBadRequest());

        mvc.perform(post(CLAIM_PATH, order.token()).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneLast4\":\" " + SUFFIX + " \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.claimed").value(true))
                .andExpect(jsonPath("$.data.canClaim").value(false))
                .andExpect(jsonPath("$.data.canOperate").value(true))
                .andExpect(jsonPath("$.data.orderId").value(order.orderId()));

        CustomerOrder stored = orders.selectById(order.orderId());
        assertThat(stored.getCustomerId()).isEqualTo(customer.getId());
        assertThat(stored.getClaimedAt()).isNotNull();
        assertThat(stored.getAgentCustomerId()).isEqualTo(order.agentCustomerId());
        assertThat(stored.getSource().name()).isEqualTo("AGENT");
        LocalDateTime claimedAt = stored.getClaimedAt();

        mvc.perform(post(CLAIM_PATH, order.token()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(order.orderId()))
                .andExpect(jsonPath("$.data.canOperate").value(true));
        assertThat(orders.selectById(order.orderId()).getClaimedAt()).isEqualTo(claimedAt);
    }

    @Test
    @DisplayName("已认领态：其他买家看不到订单、认领返回 409；认领人可在我的订单看到该订单")
    void claimedOrderIsOwnerOnlyAndAppearsInOrderList() throws Exception {
        IssuedOrder order = createOrder(PHONE, "张三");
        MockHttpSession owner = sessionOf(createCustomer());
        MockHttpSession other = sessionOf(createCustomer());
        claim(order.token(), owner, SUFFIX);

        mvc.perform(get(CLAIM_PATH, order.token()).session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.claimed").value(true))
                .andExpect(jsonPath("$.data.canClaim").value(false))
                .andExpect(jsonPath("$.data.canOperate").value(true))
                .andExpect(jsonPath("$.data.orderId").value(order.orderId()));
        mvc.perform(get(CLAIM_PATH, order.token()).session(other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.claimed").value(true))
                .andExpect(jsonPath("$.data.canClaim").value(false))
                .andExpect(jsonPath("$.data.canOperate").value(false))
                .andExpect(jsonPath("$.data.orderId").isEmpty());
        mvc.perform(post(CLAIM_PATH, order.token()).session(other))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/customer/order/{id}", order.orderId()).session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(order.orderId()));
        mvc.perform(get("/api/customer/order/{id}", order.orderId()).session(other))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/customer/order/list").session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(order.orderId()));
        mvc.perform(get("/api/customer/order/list").session(other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    @DisplayName("篡改 token、过期链接都按 404 处理，过期认领不会写入 claimed_at")
    void tamperedAndExpiredTokensAreRejected() throws Exception {
        IssuedOrder order = createOrder(PHONE, "张三");
        MockHttpSession session = sessionOf(createCustomer());
        String tampered = order.token().substring(0, order.token().length() - 1)
                + (order.token().endsWith("A") ? "B" : "A");
        mvc.perform(get(CLAIM_PATH, tampered)).andExpect(status().isNotFound());
        mvc.perform(post(CLAIM_PATH, tampered).session(session)).andExpect(status().isNotFound());

        CustomerOrder stored = orders.selectById(order.orderId());
        stored.setClaimExpiresAt(LocalDateTime.now().minusMinutes(1));
        orders.updateById(stored);
        mvc.perform(get(CLAIM_PATH, order.token()).session(session))
                .andExpect(status().isNotFound());
        mvc.perform(post(CLAIM_PATH, order.token()).session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phoneLast4\":\"" + SUFFIX + "\"}"))
                .andExpect(status().isNotFound());
        assertThat(orders.selectById(order.orderId()).getClaimedAt()).isNull();
        assertThat(orders.selectById(order.orderId()).getCustomerId()).isEqualTo(order.agentCustomerId());
    }

    @Test
    @DisplayName("占位手机号订单无需后四位即可认领，摘要显示待补充")
    void placeholderPhoneNeedsNoSuffix() throws Exception {
        IssuedOrder order = createOrder(null, "智能体买家");
        MockHttpSession session = sessionOf(createCustomer());

        mvc.perform(get(CLAIM_PATH, order.token()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requiresPhoneLast4").value(false))
                .andExpect(jsonPath("$.data.receiverPhone").value("待补充"))
                .andExpect(jsonPath("$.data.canClaim").value(true));

        mvc.perform(post(CLAIM_PATH, order.token()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.claimed").value(true))
                .andExpect(jsonPath("$.data.canOperate").value(true))
                .andExpect(jsonPath("$.data.orderId").value(order.orderId()));
        assertThat(orders.selectById(order.orderId()).getClaimedAt()).isNotNull();
    }

    @Test
    @DisplayName("认领记录只保存 token 哈希，重复签发返回同一 token 且不改变过期时间")
    void tokenStoredAsHashAndIssueIsStable() {
        IssuedOrder order = createOrder(PHONE, "张三");

        String again = claims.issue(order.orderId());
        assertThat(again).isEqualTo(order.token());
        CustomerOrder stored = orders.selectById(order.orderId());
        assertThat(stored.getClaimTokenHash()).hasSize(64).isNotEqualTo(order.token());
        assertThat(stored.getClaimExpiresAt()).isEqualTo(order.expiresAt());
        assertThat(claims.permalink(order.orderId())).endsWith("/claim/" + order.token());
    }

    private IssuedOrder createOrder(String phone, String name) {
        Customer agentCustomer = createCustomer();
        OrderDetail detail = orderService.placeForAgent(agentCustomer.getId(),
                List.of(new OrderLine(product.getId(), 1)), null, name, phone);
        long orderId = detail.id();
        String token = claims.issue(orderId);
        CustomerOrder stored = orders.selectById(orderId);
        return new IssuedOrder(orderId, token, agentCustomer.getId(), stored.getClaimExpiresAt());
    }

    private void claim(String token, MockHttpSession session, String suffix) throws Exception {
        mvc.perform(post(CLAIM_PATH, token).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phoneLast4\":\"" + suffix + "\"}"))
                .andExpect(status().isOk());
    }

    private Customer createCustomer() {
        Customer customer = new Customer();
        customer.setUsername("claim_" + UUID.randomUUID());
        customer.setPassword(UUID.randomUUID().toString());
        customer.setPhone(PHONE);
        customer.setDefaultLocation("测试地点");
        customer.setCreateTime(LocalDateTime.now());
        customers.insert(customer);
        return customer;
    }

    private MockHttpSession sessionOf(Customer customer) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CustomerSession.CUSTOMER_ID, customer.getId());
        return session;
    }

    private record IssuedOrder(long orderId, String token, long agentCustomerId, LocalDateTime expiresAt) {
    }
}
