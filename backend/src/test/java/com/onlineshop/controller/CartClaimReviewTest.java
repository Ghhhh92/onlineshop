package com.onlineshop.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.onlineshop.auth.CustomerSession;
import com.onlineshop.common.AgentException;
import com.onlineshop.dto.AgentRequests;
import com.onlineshop.dto.ClaimRequest;
import com.onlineshop.dto.OrderLine;
import com.onlineshop.entity.AgentCart;
import com.onlineshop.entity.Customer;
import com.onlineshop.entity.CustomerOrder;
import com.onlineshop.entity.Product;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.mapper.AgentCartMapper;
import com.onlineshop.mapper.CustomerMapper;
import com.onlineshop.mapper.CustomerOrderMapper;
import com.onlineshop.mapper.ProductMapper;
import com.onlineshop.service.AgentCartService;
import com.onlineshop.service.AgentCheckoutService;
import com.onlineshop.service.OrderClaimService;
import com.onlineshop.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CartClaimReviewTest {

    private static final String PHONE = "13800006789";
    private static final String CLAIM_PATH = "/api/claim/{token}";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private ProductMapper products;
    @Autowired private CustomerMapper customers;
    @Autowired private CustomerOrderMapper orders;
    @Autowired private AgentCartMapper cartMapper;
    @Autowired private AgentCartService carts;
    @Autowired private AgentCheckoutService checkout;
    @Autowired private OrderService orderService;
    @Autowired private OrderClaimService claims;

    private Product product;

    @BeforeEach
    void createProduct() {
        product = new Product();
        product.setName("评审用商品");
        product.setPrice(new BigDecimal("25.00"));
        product.setStock(5);
        product.setReservedStock(0);
        product.setStatus(ProductStatus.ON_SALE);
        product.setCreateTime(LocalDateTime.now());
        products.insert(product);
    }

    @Test
    void updatingAndCancelingCartLeavesInventoryAndOrdersUnchanged() {
        long existingOrders = orders.selectCount(null);
        String cartId = createCart();
        carts.update(cartId, new AgentRequests.CartRequest(List.of(line(3)), null));
        assertThat(carts.linesForCheckout(cartId)).singleElement().satisfies(line ->
                assertThat(line.quantity()).isEqualTo(3));

        assertThatExceptionOfType(AgentException.class)
                .isThrownBy(() -> carts.update(cartId, new AgentRequests.CartRequest(List.of(line(6)), null)));
        assertThat(carts.linesForCheckout(cartId)).singleElement().satisfies(line ->
                assertThat(line.quantity()).isEqualTo(3));

        carts.cancel(cartId);
        assertCartCannotStartCheckout(cartId);
        Product stored = products.selectById(product.getId());
        assertThat(stored.getStock()).isEqualTo(5);
        assertThat(stored.getReservedStock()).isZero();
        assertThat(orders.selectCount(null)).isEqualTo(existingOrders);
    }

    @Test
    void expiredCartIsRejectedByReadAndCheckout() {
        String cartId = createCart();
        AgentCart stored = cartMapper.selectByPublicId(cartId);
        stored.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        cartMapper.updateById(stored);

        assertThatExceptionOfType(AgentException.class).isThrownBy(() -> carts.get(cartId))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo("CART_NOT_FOUND"));
        assertCartCannotStartCheckout(cartId);
    }

    @Test
    void claimSummaryAndOrderAccessFollowTheClaimOwner() throws Exception {
        long orderId = createOrder(PHONE);
        String credential = claims.issue(orderId);
        MockHttpSession owner = customerSession();
        MockHttpSession other = customerSession();

        mvc.perform(get(CLAIM_PATH, credential)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canClaim").value(false))
                .andExpect(jsonPath("$.data.orderId").isEmpty())
                .andExpect(jsonPath("$.data.receiverPhone").value("138****"));
        mvc.perform(post(CLAIM_PATH, credential)).andExpect(status().isUnauthorized());
        mvc.perform(get(CLAIM_PATH, credential).session(owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canClaim").value(true));

        for (String suffix : List.of("89", "6789x", "1234")) {
            mvc.perform(post(CLAIM_PATH, credential).session(owner).contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(new ClaimRequest(suffix))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(CLAIM_PATH, credential).session(owner).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(new ClaimRequest(PHONE.substring(7)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.claimed").value(true))
                .andExpect(jsonPath("$.data.canOperate").value(true))
                .andExpect(jsonPath("$.data.orderId").value(orderId));

        mvc.perform(post(CLAIM_PATH, credential).session(owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(orderId));
        mvc.perform(get(CLAIM_PATH, credential).session(other)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.canClaim").value(false))
                .andExpect(jsonPath("$.data.canOperate").value(false))
                .andExpect(jsonPath("$.data.orderId").isEmpty());
        mvc.perform(post(CLAIM_PATH, credential).session(other)).andExpect(status().isConflict());
        mvc.perform(get("/api/customer/order/{id}", orderId).session(owner)).andExpect(status().isOk());
        mvc.perform(get("/api/customer/order/{id}", orderId).session(other)).andExpect(status().isNotFound());
    }

    @Test
    void expiredClaimIsRejectedAndPlaceholderPhoneNeedsNoSuffix() throws Exception {
        long orderId = createOrder(null);
        String credential = claims.issue(orderId);
        MockHttpSession customer = customerSession();
        mvc.perform(get(CLAIM_PATH, credential).session(customer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requiresPhoneLast4").value(false));

        CustomerOrder order = orders.selectById(orderId);
        order.setClaimExpiresAt(LocalDateTime.now().minusMinutes(1));
        orders.updateById(order);
        mvc.perform(get(CLAIM_PATH, credential).session(customer)).andExpect(status().isNotFound());
        mvc.perform(post(CLAIM_PATH, credential).session(customer)).andExpect(status().isNotFound());
        assertThat(orders.selectById(orderId).getClaimedAt()).isNull();

        long validOrderId = createOrder(null);
        mvc.perform(post(CLAIM_PATH, claims.issue(validOrderId)).session(customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.orderId").value(validOrderId));
    }

    private String createCart() {
        return json.valueToTree(carts.create(new AgentRequests.CartRequest(List.of(line(2)), null)))
                .path("id").asText();
    }

    private AgentRequests.Line line(int quantity) {
        return new AgentRequests.Line("P-" + product.getId(), quantity);
    }

    private void assertCartCannotStartCheckout(String cartId) {
        assertThatExceptionOfType(AgentException.class)
                .isThrownBy(() -> checkout.create(new AgentRequests.CheckoutRequest(null, null, "CNY", cartId)))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo("CART_NOT_FOUND"));
    }

    private long createOrder(String phone) {
        return orderService.placeForAgent(createCustomer().getId(), List.of(new OrderLine(product.getId(), 1)),
                null, "测试收货人", phone).id();
    }

    private MockHttpSession customerSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CustomerSession.CUSTOMER_ID, createCustomer().getId());
        return session;
    }

    private Customer createCustomer() {
        Customer customer = new Customer();
        customer.setUsername("review_" + UUID.randomUUID());
        customer.setPassword(UUID.randomUUID().toString());
        customer.setPhone(PHONE);
        customer.setDefaultLocation("评审用地点");
        customer.setCreateTime(LocalDateTime.now());
        customers.insert(customer);
        return customer;
    }
}
