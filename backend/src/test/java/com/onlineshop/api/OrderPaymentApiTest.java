package com.onlineshop.api;

import com.onlineshop.service.OrderService;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/**
 * 挑战需求 C 接口测试：支付（US-46）、待支付取消与超时（US-47）、确认收货扣减（US-51）、库存预占防超卖。
 *
 * @author 叶文锦
 * @date 2026-12-01
 */
class OrderPaymentApiTest extends ChallengeCApiTest {

    @Autowired
    private OrderService orderService;

    @Test
    @DisplayName("US-47 下单预占库存：库存不变、预占量增加、可用库存减少")
    void placeOrderReservesStock() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);

        long orderId = placeOrder(customer, productId, 2, null);

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200).body("data.status", equalTo("PENDING"));
        // 库存未扣、预占 2、可用 3
        given().get("/product/" + productId)
                .then().statusCode(200)
                .body("data.stock", equalTo(5))
                .body("data.reservedStock", equalTo(2))
                .body("data.availableStock", equalTo(3));
    }

    @Test
    @DisplayName("US-47 预占防超卖：可用库存不足时整单拦截")
    void reservationPreventsOverselling() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 1);
        addAddress(customer, "张三", true);

        placeOrder(customer, productId, 1, null); // 预占唯一一件

        given().cookie("JSESSIONID", customer).contentType(ContentType.JSON)
                .body("{\"productId\":" + productId + ",\"quantity\":1}")
                .post("/customer/order")
                .then().statusCode(400)
                .body("message", equalTo("商品「台灯」库存不足"));
    }

    @Test
    @DisplayName("US-46 发起支付：订单转待支付并返回支付单号")
    void startPaymentCreatesUnpaidOrder() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 2, null);

        String paymentNo = startPayment(customer, orderId, "BANK_CARD");

        assertThat(paymentNo).startsWith("P");
        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200).body("data.status", equalTo("UNPAID"));
        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId + "/payment")
                .then().statusCode(200)
                .body("data.paymentNo", equalTo(paymentNo))
                .body("data.amount", notNullValue());
    }

    @Test
    @DisplayName("US-46 支付成功：订单转已支付，记录支付方式与时间")
    void paymentSuccessTransitionsToPaid() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 2, null);

        String paymentNo = startPayment(customer, orderId, "ALIPAY");
        confirmPayment(customer, orderId, paymentNo, true);

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200)
                .body("data.status", equalTo("PAID"))
                .body("data.payMethod", equalTo("ALIPAY"))
                .body("data.payTime", notNullValue());
    }

    @Test
    @DisplayName("US-46 支付失败留在待支付，可重新发起并成功")
    void paymentFailureStaysUnpaidThenRetrySucceeds() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 1, null);

        String paymentNo1 = startPayment(customer, orderId, "ALIPAY");
        confirmPayment(customer, orderId, paymentNo1, false);

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200).body("data.status", equalTo("UNPAID"));

        String paymentNo2 = startPayment(customer, orderId, "WECHAT");
        assertThat(paymentNo2).isNotEqualTo(paymentNo1);
        confirmPayment(customer, orderId, paymentNo2, true);

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200)
                .body("data.status", equalTo("PAID"))
                .body("data.payMethod", equalTo("WECHAT"));
    }

    @Test
    @DisplayName("US-46 未支付订单不能确认")
    void unpaidOrderCannotBeConfirmed() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 1, null);
        startPayment(customer, orderId, "ALIPAY");

        given().cookie("JSESSIONID", seller)
                .post("/seller/order/" + orderId + "/confirm")
                .then().statusCode(400);
    }

    @Test
    @DisplayName("US-47 待支付取消：订单转已取消，释放预占库存")
    void cancelUnpaidReleasesReservation() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 2, null);
        startPayment(customer, orderId, "ALIPAY");

        given().cookie("JSESSIONID", customer)
                .post("/customer/order/" + orderId + "/cancel")
                .then().statusCode(200).body("data.status", equalTo("CANCELED"));

        given().get("/product/" + productId)
                .then().statusCode(200)
                .body("data.reservedStock", equalTo(0))
                .body("data.availableStock", equalTo(5));
    }

    @Test
    @DisplayName("US-47 已支付取消：记录模拟退款用于对账")
    void cancelPaidOrderWritesRefund() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 2, null);
        payOrder(customer, orderId);

        given().cookie("JSESSIONID", customer)
                .post("/customer/order/" + orderId + "/cancel")
                .then().statusCode(200).body("data.status", equalTo("CANCELED"));

        Integer refunds = jdbc.queryForObject(
                "SELECT COUNT(*) FROM order_refund WHERE order_id = ?", Integer.class, orderId);
        assertThat(refunds).isEqualTo(1);
    }

    @Test
    @DisplayName("US-47 24 小时超时：自动取消并释放预占")
    void timeoutCancelsUnpaidOrder() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 1, null);

        // 把下单时间拨到 25 小时前，模拟超过 24 小时未支付
        jdbc.update("UPDATE customer_order SET create_time = ? WHERE id = ?",
                LocalDateTime.now().minusHours(25), orderId);

        int canceled = orderService.cancelTimeoutOrders();
        assertThat(canceled).isEqualTo(1);

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200).body("data.status", equalTo("CANCELED"));
        given().get("/product/" + productId)
                .then().statusCode(200).body("data.availableStock", equalTo(5));
    }

    @Test
    @DisplayName("US-51 确认收货：订单转交易完成，预占转实际扣减")
    void confirmReceiptDeductsStock() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 2, null);
        payOrder(customer, orderId);
        shipOrder(seller, orderId);

        given().cookie("JSESSIONID", customer)
                .post("/customer/order/" + orderId + "/confirm-receipt")
                .then().statusCode(200).body("data.status", equalTo("COMPLETED"));

        // 库存 5 - 2 = 3，预占清零
        given().get("/product/" + productId)
                .then().statusCode(200)
                .body("data.stock", equalTo(3))
                .body("data.reservedStock", equalTo(0));
    }

    @Test
    @DisplayName("US-46 未登录下单、支付都返回 401")
    void requireLogin() {
        given().contentType(ContentType.JSON)
                .body("{\"productId\":1,\"quantity\":1}")
                .post("/customer/order")
                .then().statusCode(401);
        given().post("/customer/order/1/payment")
                .then().statusCode(401);
        given().post("/customer/order/1/confirm-receipt")
                .then().statusCode(401);
    }
}
