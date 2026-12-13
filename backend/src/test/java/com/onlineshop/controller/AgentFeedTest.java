package com.onlineshop.controller;

import com.onlineshop.entity.Category;
import com.onlineshop.entity.Product;
import com.onlineshop.entity.ProductImage;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.mapper.CategoryMapper;
import com.onlineshop.mapper.ProductImageMapper;
import com.onlineshop.mapper.ProductMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Agent+ 商品 feed：鉴权、版本、分页、真实库存与字段格式。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AgentFeedTest {

    private static final String TOKEN = "Bearer group3-agent-key";
    private static final String VERSION = "2026-11-19";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    private ProductImageMapper productImageMapper;

    @Autowired
    private CategoryMapper categoryMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM product_image");
        jdbcTemplate.update("DELETE FROM product");
        jdbcTemplate.update("DELETE FROM category");
    }

    @Test
    @DisplayName("feed 必须携带正确 token 和协议版本")
    void requiresAuthenticationAndVersion() throws Exception {
        mockMvc.perform(get("/api/agent/feed").header("API-Version", VERSION))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value("invalid_request"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.param").value("Authorization"));

        mockMvc.perform(get("/api/agent/feed")
                        .header("Authorization", "Bearer wrong-key")
                        .header("API-Version", VERSION))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/agent/feed").header("Authorization", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.headers.API-Version"));
    }

    @Test
    @DisplayName("feed 只返回在售商品，金额、库存、描述、图片和属性符合协议")
    void feedFields() throws Exception {
        Category category = category("水具");
        Product cup = product("不锈钢保温杯 500ml", "89.00", 5, 2, "SKU-CUP-500",
                "{\"颜色\":\"黑\",\"容量\":\"500ml\"}", "<p>316不锈钢，保温12小时</p>",
                category.getId(), ProductStatus.ON_SALE);
        image(cup, "/api/uploads/cup.png", 0);
        product("已下架商品", "10.00", 0, 0, "SKU-OLD", null, null, null, ProductStatus.DELISTED);
        product("交易中商品", "20.00", 2, 0, "SKU-FROZEN", null, null, null, ProductStatus.FROZEN);
        product("已售罄商品", "30.00", 0, 0, "SKU-SOLD-OUT", null, null, null, ProductStatus.ON_SALE);

        mockMvc.perform(get("/api/agent/feed")
                        .header("Authorization", TOKEN)
                        .header("API-Version", VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.products", hasSize(1)))
                .andExpect(jsonPath("$.products[0].id").value("P-" + cup.getId()))
                .andExpect(jsonPath("$.products[0].sku").value("SKU-CUP-500"))
                .andExpect(jsonPath("$.products[0].name").value("不锈钢保温杯 500ml"))
                .andExpect(jsonPath("$.products[0].price").value(8900))
                .andExpect(jsonPath("$.products[0].stock").value(5))
                .andExpect(jsonPath("$.products[0].category").value("水具"))
                .andExpect(jsonPath("$.products[0].description").value("316不锈钢，保温12小时"))
                .andExpect(jsonPath("$.products[0].images[0]")
                        .value("http://localhost:8000/api/uploads/cup.png"))
                .andExpect(jsonPath("$.products[0].attributes.容量").value("500ml"))
                .andExpect(jsonPath("$.products[0].created_at").value("2026-11-19T02:00:00Z"))
                .andExpect(jsonPath("$.products[0].updated_at").isNotEmpty());
    }

    @Test
    @DisplayName("feed 支持分页并拒绝非法页码和页大小")
    void pagination() throws Exception {
        product("第一件", "10.00", 1, 0, "SKU-1", null, null, null, ProductStatus.ON_SALE);
        product("第二件", "20.00", 1, 0, "SKU-2", null, null, null, ProductStatus.ON_SALE);

        mockMvc.perform(get("/api/agent/feed").param("page", "2").param("size", "1")
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.products", hasSize(1)));

        mockMvc.perform(get("/api/agent/feed").param("size", "101")
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.size"));

        mockMvc.perform(get("/api/agent/feed").param("page", "0")
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.param").value("$.page"));

        mockMvc.perform(get("/api/agent/feed").param("page", "abc")
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"));
    }

    @Test
    @DisplayName("发现文档无需 token，返回协议版本和 feed 地址")
    void discoveryDocument() throws Exception {
        mockMvc.perform(get("/.well-known/acp.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.protocol.name").value("acp"))
                .andExpect(jsonPath("$.protocol.supported_versions[0]").value(VERSION))
                .andExpect(jsonPath("$.endpoints.product_feed")
                        .value("http://localhost:8000/api/agent/feed"));
    }

    private Category category(String name) {
        Category category = new Category();
        category.setName(name);
        category.setParentId(Category.ROOT_PARENT_ID);
        category.setSort(0);
        category.setCreateTime(LocalDateTime.of(2026, 11, 19, 9, 0));
        categoryMapper.insert(category);
        return category;
    }

    private Product product(String name, String price, int stock, int reserved, String sku,
                            String attributes, String description, Long categoryId, ProductStatus status) {
        Product product = new Product();
        product.setName(name);
        product.setPrice(new BigDecimal(price));
        product.setStock(stock);
        product.setReservedStock(reserved);
        product.setSku(sku);
        product.setAttributes(attributes);
        product.setDescription(description);
        product.setCategoryId(categoryId);
        product.setStatus(status);
        product.setCreateTime(LocalDateTime.of(2026, 11, 19, 10, 0));
        productMapper.insert(product);
        return product;
    }

    private void image(Product product, String url, int sort) {
        ProductImage image = new ProductImage();
        image.setProductId(product.getId());
        image.setUrl(url);
        image.setSort(sort);
        productImageMapper.insert(image);
    }
}
