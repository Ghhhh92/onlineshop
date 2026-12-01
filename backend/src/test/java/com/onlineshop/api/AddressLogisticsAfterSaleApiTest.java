package com.onlineshop.api;

import io.restassured.http.ContentType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * 挑战需求 C 接口测试：收货地址（US-48）、发货与物流（US-49 / US-50）、售后申请与结果（US-52 / US-53）。
 *
 * @author 叶文锦
 * @date 2026-12-01
 */
class AddressLogisticsAfterSaleApiTest extends ChallengeCApiTest {

    @Test
    @DisplayName("US-48 首个地址自动设为默认")
    void firstAddressBecomesDefault() {
        String customer = registerCustomer("zhangsan", "13800000001");
        long addressId = addAddress(customer, "张三", false);

        given().cookie("JSESSIONID", customer).get("/customer/address/list")
                .then().statusCode(200)
                .body("data.size()", equalTo(1))
                .body("data[0].id", equalTo((int) addressId))
                .body("data[0].isDefault", equalTo(true));
    }

    @Test
    @DisplayName("US-48 设置默认地址：其余地址取消默认")
    void setDefaultSwitches() {
        String customer = registerCustomer("zhangsan", "13800000001");
        long first = addAddress(customer, "张三", true);
        long second = addAddress(customer, "李四", false);

        given().cookie("JSESSIONID", customer)
                .post("/customer/address/" + second + "/default")
                .then().statusCode(200);

        given().cookie("JSESSIONID", customer).get("/customer/address/list")
                .then().statusCode(200)
                .body("data.size()", equalTo(2))
                .body("data[0].id", equalTo((int) second))
                .body("data[0].isDefault", equalTo(true));
    }

    @Test
    @DisplayName("US-48 删除默认地址后自动顺延一个默认")
    void deleteDefaultPromotesNext() {
        String customer = registerCustomer("zhangsan", "13800000001");
        long first = addAddress(customer, "张三", true);
        addAddress(customer, "李四", false);

        given().cookie("JSESSIONID", customer)
                .delete("/customer/address/" + first)
                .then().statusCode(200);

        given().cookie("JSESSIONID", customer).get("/customer/address/list")
                .then().statusCode(200)
                .body("data.size()", equalTo(1))
                .body("data[0].isDefault", equalTo(true));
    }

    @Test
    @DisplayName("US-48 没有地址时下单被拒绝")
    void placeOrderWithoutAddressFails() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);

        given().cookie("JSESSIONID", customer).contentType(ContentType.JSON)
                .body("{\"productId\":" + productId + ",\"quantity\":1}")
                .post("/customer/order")
                .then().statusCode(400)
                .body("message", equalTo("请先添加收货地址"));
    }

    @Test
    @DisplayName("US-48 下单保存收货信息快照，后续改默认不影响历史订单")
    void orderKeepsAddressSnapshot() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        long addrA = addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 1, addrA);

        // 新增一个地址并设为默认，原地址不再是默认
        addAddress(customer, "李四", true);

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200)
                .body("data.receiverName", equalTo("张三"));
    }

    @Test
    @DisplayName("US-49 发货必填物流公司与运单号")
    void shipRequiresLogisticsInfo() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 1, null);
        payOrder(customer, orderId);
        given().cookie("JSESSIONID", seller)
                .post("/seller/order/" + orderId + "/confirm").then().statusCode(200);
        given().cookie("JSESSIONID", seller)
                .post("/seller/order/" + orderId + "/prepare").then().statusCode(200);

        // 缺物流信息 → 400
        given().cookie("JSESSIONID", seller).contentType(ContentType.JSON)
                .body("{}")
                .post("/seller/order/" + orderId + "/ship")
                .then().statusCode(400);

        // 填写后发货成功
        given().cookie("JSESSIONID", seller).contentType(ContentType.JSON)
                .body("{\"logisticsCompany\":\"顺丰速运\",\"trackingNo\":\"SF1234567890\"}")
                .post("/seller/order/" + orderId + "/ship")
                .then().statusCode(200).body("data.status", equalTo("SHIPPED"));
    }

    @Test
    @DisplayName("US-50 追加物流节点并查询")
    void appendAndQueryLogisticsNodes() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 1, null);
        payOrder(customer, orderId);
        shipOrder(seller, orderId);

        given().cookie("JSESSIONID", seller).contentType(ContentType.JSON)
                .body("{\"status\":\"运输中\",\"description\":\"已到达杭州中转站\"}")
                .post("/seller/order/" + orderId + "/logistics")
                .then().statusCode(200);

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId + "/logistics")
                .then().statusCode(200)
                .body("data.logisticsCompany", equalTo("顺丰速运"))
                .body("data.trackingNo", equalTo("SF1234567890"))
                .body("data.nodes.size()", equalTo(1))
                .body("data.nodes[0].status", equalTo("运输中"));
    }

    @Test
    @DisplayName("US-52 已支付订单可发起售后，状态为已提交")
    void submitAfterSale() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 2, null);
        payOrder(customer, orderId);

        long orderItemId = eligibleItemId(customer, orderId);

        given().cookie("JSESSIONID", customer).contentType(ContentType.JSON)
                .body("{\"orderItemId\":" + orderItemId + ",\"title\":\"质量问题\",\"description\":\"屏幕有划痕\",\"images\":[]}")
                .post("/customer/after-sale")
                .then().statusCode(200)
                .body("data.status", equalTo("SUBMITTED"))
                .body("data.afterSaleNo", org.hamcrest.Matchers.notNullValue());
    }

    @Test
    @DisplayName("US-52 待支付订单不可申请售后")
    void aftersaleRequiresPaidOrder() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 1, null);
        startPayment(customer, orderId, "ALIPAY"); // 待支付

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200).body("data.afterSaleItems.size()", equalTo(0));

        // 直接拿明细 id 发起也会被拒绝
        long orderItemId = jdbc.queryForObject(
                "SELECT id FROM customer_order_item WHERE order_id = ?", Long.class, orderId);
        given().cookie("JSESSIONID", customer).contentType(ContentType.JSON)
                .body("{\"orderItemId\":" + orderItemId + ",\"title\":\"质量问题\",\"description\":\"屏幕有划痕\",\"images\":[]}")
                .post("/customer/after-sale")
                .then().statusCode(400)
                .body("message", equalTo("当前订单状态不可申请售后"));
    }

    @Test
    @DisplayName("US-53 售后退货：确认收货后回补库存")
    void afterSaleReturnRestocks() {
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

        long orderItemId = eligibleItemId(customer, orderId);
        long afterSaleId = submitAfterSale(customer, orderItemId);

        given().cookie("JSESSIONID", seller).contentType(ContentType.JSON)
                .body("{\"resultType\":\"RETURN\",\"remark\":\"同意退货\"}")
                .post("/seller/after-sale/" + afterSaleId + "/result")
                .then().statusCode(200)
                .body("data.status", equalTo("FINISHED"))
                .body("data.resultType", equalTo("RETURN"));

        // 确认收货后库存 3，退货回补到 5
        given().get("/product/" + productId)
                .then().statusCode(200).body("data.stock", equalTo(5));
    }

    @Test
    @DisplayName("US-53 售后退款：按明细金额生成退款记录用于对账")
    void afterSaleRefundWritesRefundRecord() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 2, null); // 总价 70
        payOrder(customer, orderId);

        long orderItemId = eligibleItemId(customer, orderId);
        long afterSaleId = submitAfterSale(customer, orderItemId);

        given().cookie("JSESSIONID", seller).contentType(ContentType.JSON)
                .body("{\"resultType\":\"REFUND\",\"remark\":\"仅退款\"}")
                .post("/seller/after-sale/" + afterSaleId + "/result")
                .then().statusCode(200)
                .body("data.status", equalTo("FINISHED"))
                .body("data.resultType", equalTo("REFUND"));

        BigDecimal amount = jdbc.queryForObject(
                "SELECT amount FROM order_refund WHERE order_id = ?", BigDecimal.class, orderId);
        assertThat(amount).isEqualByComparingTo("70.00");
    }

    @Test
    @DisplayName("US-52 订单详情的明细带 id，afterSaleItems 就是可售后明细 id（前端据此显示「申请售后」）")
    void orderDetailExposesItemIdForAfterSale() {
        String customer = registerCustomer("zhangsan", "13800000001");
        String seller = loginSeller();
        long productId = publishProduct(seller, "台灯", "35.00", 5);
        addAddress(customer, "张三", true);
        long orderId = placeOrder(customer, productId, 2, null);
        payOrder(customer, orderId);

        long itemId = jdbc.queryForObject(
                "SELECT id FROM customer_order_item WHERE order_id = ?", Long.class, orderId);

        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200)
                .body("data.items[0].id", equalTo((int) itemId))
                .body("data.items[0].productId", equalTo((int) productId))
                .body("data.afterSaleItems[0]", equalTo((int) itemId));

        // 已发起售后后，该明细从 afterSaleItems 移除，前端不再显示「申请售后」
        submitAfterSale(customer, itemId);
        given().cookie("JSESSIONID", customer).get("/customer/order/" + orderId)
                .then().statusCode(200)
                .body("data.afterSaleItems.size()", equalTo(0));
    }

    // ===== helper =====

    private long eligibleItemId(String customerSession, long orderId) {
        return given().cookie("JSESSIONID", customerSession).get("/customer/order/" + orderId)
                .then().statusCode(200)
                .extract().jsonPath().getLong("data.afterSaleItems[0]");
    }

    private long submitAfterSale(String customerSession, long orderItemId) {
        return given().cookie("JSESSIONID", customerSession).contentType(ContentType.JSON)
                .body("{\"orderItemId\":" + orderItemId + ",\"title\":\"质量问题\",\"description\":\"有瑕疵\",\"images\":[]}")
                .post("/customer/after-sale")
                .then().statusCode(200)
                .extract().jsonPath().getLong("data.id");
    }
}
