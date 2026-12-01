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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 订单全流程（挑战需求 B）：下单、商家确认/备货/发货/交易完成、客户与商家的取消边界。
 * 每个用例结束后回滚。
 *
 * @author 高佳豪
 * @date 2026-11-17
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OrderLifecycleTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.onlineshop.service.OrderService orderService;

    private MockHttpSession customer;
    private MockHttpSession seller;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM customer_order_item");
        jdbcTemplate.update("DELETE FROM customer_order");
        jdbcTemplate.update("DELETE FROM product_image");
        jdbcTemplate.update("DELETE FROM product");
        jdbcTemplate.update("DELETE FROM customer");

        customer = (MockHttpSession) mockMvc.perform(post("/api/customer/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"zhangsan\",\"password\":\"abc12345\",\"phone\":\"13800000001\","
                                + "\"defaultLocation\":\"食堂\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);

        mockMvc.perform(post("/api/customer/address").session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"receiverName":"张三","phone":"13800000001","region":"浙江杭州","detail":"校门"}
                                """))
                .andExpect(status().isOk());

        seller = (MockHttpSession) mockMvc.perform(post("/api/seller/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    @Test
    void defaultAddressAndOrderSnapshot() throws Exception {
        Product product = product("台灯", "35.00", 5);
        String orderRequest = """
                {"productId":%d,"quantity":1}
                """.formatted(product.getId());
        long firstId = jdbcTemplate.queryForObject("SELECT id FROM customer_address", Long.class);

        mockMvc.perform(post("/api/customer/address").session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"receiverName":"李四","phone":"13800000002","region":"浙江杭州",
                                 "detail":"宿舍","isDefault":true}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.isDefault").value(true));
        mockMvc.perform(get("/api/customer/address/list").session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].receiverName").value("李四"))
                .andExpect(jsonPath("$.data[1].isDefault").value(false));

        JsonNode order = objectMapper.readTree(mockMvc.perform(post("/api/customer/order").session(customer)
                        .contentType(MediaType.APPLICATION_JSON).content(orderRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.receiverAddress").value("浙江杭州 宿舍"))
                .andReturn().getResponse().getContentAsString()).path("data");

        long newDefaultId = jdbcTemplate.queryForObject(
                "SELECT id FROM customer_address WHERE is_default = TRUE", Long.class);
        mockMvc.perform(put("/api/customer/address/" + newDefaultId).session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"receiverName":"李四","phone":"13800000002","region":"浙江杭州","detail":"教学楼"}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/customer/order/" + order.path("id").asLong()).session(customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.receiverAddress").value("浙江杭州 宿舍"));

        mockMvc.perform(delete("/api/customer/address/" + newDefaultId).session(customer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/customer/address/list").session(customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(firstId))
                .andExpect(jsonPath("$.data[0].isDefault").value(true));
        mockMvc.perform(delete("/api/customer/address/" + firstId).session(customer))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/customer/order").session(customer)
                        .contentType(MediaType.APPLICATION_JSON).content(orderRequest))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("请先添加收货地址"));
    }

    @Test
    @DisplayName("下单：订单进入客户下单，金额按单价乘数量，商品名与单价作为快照保存，库存不扣")
    void placeOrder() throws Exception {
        Product product = product("台灯", "35.00", 5);

        mockMvc.perform(post("/api/customer/order")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.statusText").value("客户下单"))
                .andExpect(jsonPath("$.data.totalAmount").value(70.0))
                .andExpect(jsonPath("$.data.items[0].productName").value("台灯"))
                .andExpect(jsonPath("$.data.items[0].price").value(35.0))
                .andExpect(jsonPath("$.data.items[0].quantity").value(2))
                .andExpect(jsonPath("$.data.orderNo").isNotEmpty());

        assertThat(productMapper.selectById(product.getId()).getStock()).isEqualTo(5);
    }

    @Test
    @DisplayName("下单校验：已下架商品、库存不足都整单拦截")
    void placeRejectsInvalidProduct() throws Exception {
        Product delisted = product("旧台灯", "20.00", 5);
        delisted.setStatus(ProductStatus.DELISTED);
        productMapper.updateById(delisted);
        Product few = product("小说", "12.50", 1);

        mockMvc.perform(post("/api/customer/order")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + delisted.getId() + ",\"quantity\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("商品「旧台灯」已下架，不能下单"));

        mockMvc.perform(post("/api/customer/order")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + few.getId() + ",\"quantity\":2}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("商品「小说」库存不足"));
    }

    @Test
    @DisplayName("完整推进：下单预占库存，确认、备货、发货不扣减，客户确认收货时转为实际扣减")
    void fullLifecycle() throws Exception {
        Product product = product("台灯", "35.00", 5);
        long orderId = placeAndPay(product, 2);

        Product reserved = productMapper.selectById(product.getId());
        assertThat(reserved.getStock()).isEqualTo(5);
        assertThat(reserved.getReservedStock()).isEqualTo(2);

        mockMvc.perform(post("/api/seller/order/" + orderId + "/confirm").session(seller))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"));
        mockMvc.perform(post("/api/seller/order/" + orderId + "/prepare").session(seller))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PREPARED"));
        mockMvc.perform(post("/api/seller/order/" + orderId + "/ship").session(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"logisticsCompany":"顺丰","trackingNo":"SF123456"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SHIPPED"));
        assertThat(productMapper.selectById(product.getId()).getStock()).isEqualTo(5);

        mockMvc.perform(post("/api/customer/order/" + orderId + "/confirm-receipt").session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        Product after = productMapper.selectById(product.getId());
        assertThat(after.getStock()).isEqualTo(3);
        assertThat(after.getReservedStock()).isZero();
        assertThat(after.getStatus()).isEqualTo(ProductStatus.ON_SALE);
    }

    @Test
    @DisplayName("交易完成扣到 0：商品自动转为售罄")
    void completeToZeroBecomesSalesOut() throws Exception {
        Product product = product("孤品", "99.00", 2);
        long orderId = placeAndPay(product, 2);
        advanceToShipped(orderId);

        mockMvc.perform(post("/api/customer/order/" + orderId + "/confirm-receipt").session(customer))
                .andExpect(status().isOk());

        Product after = productMapper.selectById(product.getId());
        assertThat(after.getStock()).isZero();
        assertThat(after.getReservedStock()).isZero();
        assertThat(after.getStatus()).isEqualTo(ProductStatus.SALES_OUT);
    }

    @Test
    @DisplayName("库存预占：可用库存不足时下单拦截，取消后释放预占可以再下单")
    void reservationPreventsOversell() throws Exception {
        Product product = product("台灯", "35.00", 2);
        long first = place(product, 2);

        mockMvc.perform(get("/api/product/list").param("keyword", "台灯"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].stock").value(2))
                .andExpect(jsonPath("$.data.records[0].reservedStock").value(2))
                .andExpect(jsonPath("$.data.records[0].availableStock").value(0));

        mockMvc.perform(post("/api/customer/order")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"quantity\":2}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("商品「台灯」库存不足"));

        mockMvc.perform(post("/api/customer/order/" + first + "/cancel").session(customer))
                .andExpect(status().isOk());
        assertThat(productMapper.selectById(product.getId()).getReservedStock()).isZero();

        mockMvc.perform(post("/api/customer/order")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"quantity\":2}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("客户取消：开始发货之前可以取消，已发货之后不能取消")
    void customerCancelBoundary() throws Exception {
        Product product = product("台灯", "35.00", 5);

        long pending = place(product, 1);
        mockMvc.perform(post("/api/customer/order/" + pending + "/cancel").session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));

        long paid = placeAndPay(product, 1);
        mockMvc.perform(post("/api/customer/order/" + paid + "/cancel").session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));

        long shipped = placeAndPay(product, 1);
        advanceToShipped(shipped);
        mockMvc.perform(post("/api/customer/order/" + shipped + "/cancel").session(customer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("订单已发货，不能取消"));
    }

    @Test
    @DisplayName("商家取消：已发货也能取消，交易完成后不能取消")
    void sellerCancelBoundary() throws Exception {
        Product product = product("台灯", "35.00", 5);

        long shipped = placeAndPay(product, 1);
        advanceToShipped(shipped);
        mockMvc.perform(post("/api/seller/order/" + shipped + "/cancel").session(seller))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));

        long completed = placeAndPay(product, 1);
        advanceToShipped(completed);
        mockMvc.perform(post("/api/customer/order/" + completed + "/confirm-receipt").session(customer));
        mockMvc.perform(post("/api/seller/order/" + completed + "/cancel").session(seller))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("订单已交易完成，不能取消"));
    }

    @Test
    @DisplayName("客户只能取消和查看自己的订单，别人的订单按不存在处理")
    void cannotTouchOthersOrder() throws Exception {
        Product product = product("台灯", "35.00", 5);
        long orderId = place(product, 1);

        MockHttpSession other = (MockHttpSession) mockMvc.perform(post("/api/customer/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"lisi\",\"password\":\"abc12345\",\"phone\":\"13800000002\","
                                + "\"defaultLocation\":\"食堂\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);

        mockMvc.perform(post("/api/customer/order/" + orderId + "/cancel").session(other))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/customer/order/" + orderId).session(other))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/customer/order/list").session(other))
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    @DisplayName("卖家订单带下单客户信息，客户自己查看时不带")
    void sellerOrderCarriesCustomerInfo() throws Exception {
        Product product = product("台灯", "35.00", 5);
        long orderId = place(product, 1);

        mockMvc.perform(get("/api/seller/order/" + orderId).session(seller))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.customerUsername").value("zhangsan"))
                .andExpect(jsonPath("$.data.customerPhone").value("13800000001"));

        mockMvc.perform(get("/api/seller/order/list").session(seller))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].customerUsername").value("zhangsan"));

        mockMvc.perform(get("/api/customer/order/" + orderId).session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.customerUsername").isEmpty());
    }

    @Test
    @DisplayName("未登录：客户下单、卖家推进订单都返回 401")
    void requireLogin() throws Exception {
        mockMvc.perform(post("/api/customer/order")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":1,\"quantity\":1}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/seller/order/1/confirm"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("支付失败留在待支付，可以重新发起并支付成功")
    void paymentFailureCanRetry() throws Exception {
        Product product = product("台灯", "35.00", 5);
        long orderId = place(product, 1);

        MvcResult first = mockMvc.perform(post("/api/customer/order/" + orderId + "/payment")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"BANK_CARD\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String firstNo = objectMapper.readTree(first.getResponse().getContentAsString())
                .path("data").path("paymentNo").asText();
        mockMvc.perform(post("/api/customer/order/" + orderId + "/payment/confirm")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentNo\":\"" + firstNo + "\",\"success\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UNPAID"));

        MvcResult second = mockMvc.perform(post("/api/customer/order/" + orderId + "/payment")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"ALIPAY\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String secondNo = objectMapper.readTree(second.getResponse().getContentAsString())
                .path("data").path("paymentNo").asText();
        mockMvc.perform(post("/api/customer/order/" + orderId + "/payment/confirm")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentNo\":\"" + secondNo + "\",\"success\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.payMethod").value("ALIPAY"));
    }

    @Test
    @DisplayName("支付超时：超过 24 小时未支付自动取消，并释放预占库存")
    void timeoutCancelsUnpaidOrder() throws Exception {
        Product product = product("台灯", "35.00", 3);
        long orderId = place(product, 2);
        assertThat(productMapper.selectById(product.getId()).getReservedStock()).isEqualTo(2);

        jdbcTemplate.update("UPDATE customer_order SET create_time = ? WHERE id = ?",
                LocalDateTime.now().minusHours(25), orderId);
        assertThat(orderService.cancelTimeoutOrders()).isEqualTo(1);

        mockMvc.perform(get("/api/customer/order/" + orderId).session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));
        assertThat(productMapper.selectById(product.getId()).getReservedStock()).isZero();
    }

    @Test
    void shipmentRequiresTrackingAndShowsLogisticsChronologically() throws Exception {
        long orderId = placeAndPay(product("物流测试", "35.00", 3), 1);
        String customerLogistics = "/api/customer/order/" + orderId + "/logistics";
        String sellerLogistics = "/api/seller/order/" + orderId + "/logistics";
        mockMvc.perform(get(customerLogistics).session(customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.nodes").isEmpty());
        mockMvc.perform(post("/api/seller/order/" + orderId + "/ship").session(seller))
                .andExpect(status().isBadRequest());
        advanceToShipped(orderId);

        for (String time : java.util.List.of("2026-12-02 10:00:00", "2026-12-02 09:00:00")) {
            mockMvc.perform(post(sellerLogistics).session(seller).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"status":"运输中","description":"离开转运站","time":"%s"}
                                    """.formatted(time)))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get(customerLogistics).session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.logisticsCompany").value("顺丰"))
                .andExpect(jsonPath("$.data.trackingNo").value("SF123456"))
                .andExpect(jsonPath("$.data.nodes[0].time").value("2026-12-02 09:00:00"))
                .andExpect(jsonPath("$.data.nodes[1].time").value("2026-12-02 10:00:00"));
    }

    @Test
    void completedReturnRestocksSoldOutProductOnce() throws Exception {
        Product product = product("退货测试", "35.00", 1);
        long orderId = placeAndPay(product, 1);
        advanceToShipped(orderId);
        mockMvc.perform(post("/api/customer/order/" + orderId + "/confirm-receipt").session(customer))
                .andExpect(status().isOk());
        assertThat(productMapper.selectById(product.getId()).getStatus()).isEqualTo(ProductStatus.SALES_OUT);

        long itemId = itemId(orderId);
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        JsonNode image = data(mockMvc.perform(multipart("/api/customer/after-sale/image").file(
                        new MockMultipartFile("file", "issue.png", "image/png", png)).session(customer))
                .andExpect(status().isOk()).andReturn());
        String url = image.path("url").asText();
        mockMvc.perform(get(url).session(customer)).andExpect(status().isOk());
        mockMvc.perform(get(url).session(seller)).andExpect(status().isOk());
        mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(url.replace("/api/after-sale/image/", "/api/uploads/after-sale/")))
                .andExpect(status().isNotFound());
        long id = submitAfterSale(itemId, "[\"%s\"]".formatted(image.path("url").asText()));
        mockMvc.perform(get("/api/customer/after-sale/" + id).session(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.images[0]").value(image.path("url").asText()));
        mockMvc.perform(get("/api/customer/order/" + orderId).session(customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.afterSaleItems").isEmpty());

        String result = "/api/seller/after-sale/" + id + "/result";
        String body = """
                {"resultType":"RETURN","remark":"已收到退货","returnTrackingNo":"RET001"}
                """;
        mockMvc.perform(post(result).session(seller).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("FINISHED"));
        mockMvc.perform(post(result).session(seller).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        Product restocked = productMapper.selectById(product.getId());
        assertThat(restocked.getStock()).isEqualTo(1);
        assertThat(restocked.getReservedStock()).isZero();
        assertThat(restocked.getStatus()).isEqualTo(ProductStatus.ON_SALE);
    }

    @Test
    void beforeReceiptReturnReleasesReservationWithoutCreditOrLaterDeduction() throws Exception {
        Product product = product("预占退货测试", "35.00", 1);
        long orderId = placeAndPay(product, 1);
        advanceToShipped(orderId);
        long id = submitAfterSale(itemId(orderId), "[]");
        mockMvc.perform(post("/api/seller/after-sale/" + id + "/result").session(seller)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"resultType":"RETURN"}
                                """))
                .andExpect(status().isOk());
        assertThat(productMapper.selectById(product.getId()).getReservedStock()).isZero();
        long otherOrder = place(product, 1);

        mockMvc.perform(post("/api/customer/order/" + orderId + "/confirm-receipt").session(customer))
                .andExpect(status().isOk());
        Product available = productMapper.selectById(product.getId());
        assertThat(available.getStock()).isEqualTo(1);
        assertThat(available.getReservedStock()).isEqualTo(1);
        assertThat(otherOrder).isNotEqualTo(orderId);
    }

    @Test
    void afterSaleRefundAndCancellationReconcileToOrderTotal() throws Exception {
        long orderId = placeAndPay(product("退款对账测试", "35.00", 3), 2);
        long itemId = itemId(orderId);
        mockMvc.perform(get("/api/customer/order/" + orderId).session(customer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.afterSaleItems[0]").value(itemId));
        long id = submitAfterSale(itemId, "[]");
        String result = "/api/seller/after-sale/" + id + "/result";
        mockMvc.perform(post(result).session(seller).contentType(MediaType.APPLICATION_JSON).content("""
                        {"resultType":"REFUND","refundAmount":70.01}
                        """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(result).session(seller).contentType(MediaType.APPLICATION_JSON).content("""
                        {"resultType":"REFUND","refundAmount":20}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.refundAmount").value(20));

        assertThat(jdbcTemplate.queryForObject("SELECT amount FROM order_refund WHERE after_sale_id = ?",
                BigDecimal.class, id)).isEqualByComparingTo("20.00");
        mockMvc.perform(post("/api/customer/order/" + orderId + "/cancel").session(customer))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT SUM(amount) FROM order_refund WHERE order_id = ?",
                BigDecimal.class, orderId)).isEqualByComparingTo("70.00");
    }

    private long itemId(long orderId) {
        return jdbcTemplate.queryForObject("SELECT id FROM customer_order_item WHERE order_id = ?", Long.class, orderId);
    }

    private long submitAfterSale(long itemId, String images) throws Exception {
        return data(mockMvc.perform(post("/api/customer/after-sale").session(customer)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"orderItemId":%d,"title":"商品有问题","description":"说明","images":%s}
                                """.formatted(itemId, images)))
                .andExpect(status().isOk()).andReturn()).path("id").asLong();
    }

    private JsonNode data(MvcResult response) throws Exception {
        return objectMapper.readTree(response.getResponse().getContentAsString()).path("data");
    }

    // ===== 辅助方法 =====

    private long place(Product product, int quantity) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customer/order")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":" + product.getId() + ",\"quantity\":" + quantity + "}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.path("data").path("id").asLong();
    }

    private void pay(long orderId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customer/order/" + orderId + "/payment")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"ALIPAY\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String paymentNo = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("paymentNo").asText();
        mockMvc.perform(post("/api/customer/order/" + orderId + "/payment/confirm")
                        .session(customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentNo\":\"" + paymentNo + "\",\"success\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"));
    }

    private long placeAndPay(Product product, int quantity) throws Exception {
        long orderId = place(product, quantity);
        pay(orderId);
        return orderId;
    }

    private void advanceToShipped(long orderId) throws Exception {
        mockMvc.perform(post("/api/seller/order/" + orderId + "/confirm").session(seller))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/seller/order/" + orderId + "/prepare").session(seller))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/seller/order/" + orderId + "/ship").session(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"logisticsCompany":"顺丰","trackingNo":"SF123456"}
                                """))
                .andExpect(status().isOk());
    }

    private Product product(String name, String price, int stock) {
        Product product = new Product();
        product.setName(name);
        product.setPrice(new BigDecimal(price));
        product.setStock(stock);
        product.setStatus(ProductStatus.ON_SALE);
        product.setCreateTime(LocalDateTime.of(2026, 11, 1, 9, 0));
        productMapper.insert(product);
        return product;
    }
}
