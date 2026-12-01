package com.onlineshop.api;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static io.restassured.RestAssured.given;

/**
 * 挑战需求 C 接口测试基类（REST Assured + 随机端口 + H2）。
 * 与 {@link BaseApiTest} 不同：这里测的是支付 / 预占 / 地址 / 物流 / 售后链路，
 * 每个用例前清空订单与商品相关业务表（seller 种子账号保留）。
 *
 * @author 叶文锦
 * @date 2026-12-01
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class ChallengeCApiTest {

    @LocalServerPort
    private int port;

    @Autowired
    protected JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.basePath = "/api";
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
        cleanDatabase();
    }

    /**
     * 接口测试走真实 HTTP，不受测试事务回滚保护，数据会真实落库。
     * 因此每个用例结束后也要清理，否则会污染后面跑的其它测试类（如 customer.username 唯一约束冲突）。
     */
    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    private void cleanDatabase() {
        // 先删子表再删父表，避免外键依赖报错
        jdbc.execute("DELETE FROM after_sale");
        jdbc.execute("DELETE FROM order_logistics_node");
        jdbc.execute("DELETE FROM order_refund");
        jdbc.execute("DELETE FROM order_payment");
        jdbc.execute("DELETE FROM customer_order_item");
        jdbc.execute("DELETE FROM customer_order");
        jdbc.execute("DELETE FROM customer_cart");
        jdbc.execute("DELETE FROM customer_favorite");
        jdbc.execute("DELETE FROM customer_address");
        jdbc.execute("DELETE FROM product_image");
        jdbc.execute("DELETE FROM purchase_intent");
        jdbc.execute("DELETE FROM product");
        jdbc.execute("DELETE FROM customer");
    }

    // ===== 常用 helper =====

    protected String registerCustomer(String username, String phone) {
        return given().contentType(ContentType.JSON)
                .body("{\"username\":\"" + username + "\",\"password\":\"abc12345\",\"phone\":\"" + phone
                        + "\",\"defaultLocation\":\"食堂\"}")
                .post("/customer/register")
                .then().statusCode(200)
                .extract().cookie("JSESSIONID");
    }

    protected String loginSeller() {
        return given().contentType(ContentType.JSON)
                .body("{\"username\":\"admin\",\"password\":\"123456\"}")
                .post("/seller/login")
                .then().statusCode(200)
                .extract().cookie("JSESSIONID");
    }

    protected long publishProduct(String sellerSession, String name, String price, int stock) {
        return given().cookie("JSESSIONID", sellerSession).contentType(ContentType.JSON)
                .body("{\"name\":\"" + name + "\",\"price\":" + price + ",\"stock\":" + stock + "}")
                .post("/product/publish")
                .then().statusCode(200)
                .extract().jsonPath().getLong("data.id");
    }

    protected long addAddress(String customerSession, String receiverName, boolean isDefault) {
        return given().cookie("JSESSIONID", customerSession).contentType(ContentType.JSON)
                .body("{\"receiverName\":\"" + receiverName + "\",\"phone\":\"13800000001\","
                        + "\"region\":\"浙江省 杭州市 西湖区\",\"detail\":\"浙大路 1 号\",\"isDefault\":" + isDefault + "}")
                .post("/customer/address")
                .then().statusCode(200)
                .extract().jsonPath().getLong("data.id");
    }

    protected long placeOrder(String customerSession, long productId, int quantity, Long addressId) {
        String body = addressId == null
                ? "{\"productId\":" + productId + ",\"quantity\":" + quantity + "}"
                : "{\"productId\":" + productId + ",\"quantity\":" + quantity + ",\"addressId\":" + addressId + "}";
        return given().cookie("JSESSIONID", customerSession).contentType(ContentType.JSON)
                .body(body)
                .post("/customer/order")
                .then().statusCode(200)
                .extract().jsonPath().getLong("data.id");
    }

    /** 发起支付，返回支付单号 */
    protected String startPayment(String customerSession, long orderId, String method) {
        return given().cookie("JSESSIONID", customerSession).contentType(ContentType.JSON)
                .body("{\"method\":\"" + method + "\"}")
                .post("/customer/order/" + orderId + "/payment")
                .then().statusCode(200)
                .extract().jsonPath().getString("data.paymentNo");
    }

    protected void confirmPayment(String customerSession, long orderId, String paymentNo, boolean success) {
        given().cookie("JSESSIONID", customerSession).contentType(ContentType.JSON)
                .body("{\"paymentNo\":\"" + paymentNo + "\",\"success\":" + success + "}")
                .post("/customer/order/" + orderId + "/payment/confirm")
                .then().statusCode(200);
    }

    /** 推进到「已支付」 */
    protected long payOrder(String customerSession, long orderId) {
        String paymentNo = startPayment(customerSession, orderId, "ALIPAY");
        confirmPayment(customerSession, orderId, paymentNo, true);
        return orderId;
    }

    /** 卖家推进：确认 → 备货完成 → 发货（已支付订单） */
    protected void shipOrder(String sellerSession, long orderId) {
        given().cookie("JSESSIONID", sellerSession)
                .post("/seller/order/" + orderId + "/confirm").then().statusCode(200);
        given().cookie("JSESSIONID", sellerSession)
                .post("/seller/order/" + orderId + "/prepare").then().statusCode(200);
        given().cookie("JSESSIONID", sellerSession).contentType(ContentType.JSON)
                .body("{\"logisticsCompany\":\"顺丰速运\",\"trackingNo\":\"SF1234567890\"}")
                .post("/seller/order/" + orderId + "/ship").then().statusCode(200);
    }
}
