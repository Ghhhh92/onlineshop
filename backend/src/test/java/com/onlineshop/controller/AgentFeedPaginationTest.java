package com.onlineshop.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 迭代 6 回归：feed 分页顺序/边界、direct 库存口径，以及无属性/无图/无描述商品的兜底字段。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AgentFeedPaginationTest {

    private static final String TOKEN = "Bearer group3-agent-key";
    private static final String VERSION = "2026-11-19";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ProductMapper productMapper;
    @Autowired private ProductImageMapper productImageMapper;
    @Autowired private CategoryMapper categoryMapper;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM product_image");
        jdbc.update("DELETE FROM product");
        jdbc.update("DELETE FROM category");
    }

    @Test
    @DisplayName("feed 分页按创建时间倒序且跨页不重不漏，超出末页返回空列表与真实 total")
    void pagesAreOrderedAndCompleteWithoutDuplicates() throws Exception {
        LocalDateTime base = LocalDateTime.of(2026, 12, 1, 9, 0);
        List<Long> ids = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            Product product = product("分页商品" + i, "10.00", 2, 0, "SKU-PAGE-" + i,
                    base.plusMinutes(i), ProductStatus.ON_SALE);
            ids.add(product.getId());
        }
        List<String> expected = new ArrayList<>();
        for (int i = ids.size() - 1; i >= 0; i--) {
            expected.add("P-" + ids.get(i));
        }

        List<String> actual = new ArrayList<>();
        for (int page = 1; page <= 3; page++) {
            JsonNode body = feed("?page=" + page + "&size=2");
            assertThat(body.path("page").asInt()).isEqualTo(page);
            assertThat(body.path("size").asInt()).isEqualTo(2);
            assertThat(body.path("total").asLong()).isEqualTo(5);
            for (JsonNode item : body.path("products")) {
                actual.add(item.path("id").asText());
            }
        }
        assertThat(actual).containsExactlyElementsOf(expected);
        assertThat(new HashSet<>(actual)).hasSize(5);

        JsonNode beyond = feed("?page=4&size=2");
        assertThat(beyond.path("total").asLong()).isEqualTo(5);
        assertThat(beyond.path("products")).isEmpty();
    }

    @Test
    @DisplayName("feed 页大小边界：size=100 合法，size=0/负数与 page<=0 返回 INVALID_PARAMS")
    void sizeAndPageBoundaries() throws Exception {
        product("边界商品", "10.00", 1, 0, "SKU-EDGE-1", LocalDateTime.now(), ProductStatus.ON_SALE);

        mockMvc.perform(get("/api/agent/feed").param("size", "100")
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.products", hasSize(1)));

        mockMvc.perform(get("/api/agent/feed").param("size", "0")
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMS"))
                .andExpect(jsonPath("$.param").value("$.size"));
        mockMvc.perform(get("/api/agent/feed").param("size", "-1")
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.param").value("$.size"));
        mockMvc.perform(get("/api/agent/feed").param("page", "-5")
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.param").value("$.page"));
    }

    @Test
    @DisplayName("feed 库存取 direct 口径的 stock，不被 reserved_stock 扣减，stock=0 即使在售也不返回")
    void feedUsesDirectStockNotAvailableStock() throws Exception {
        Product reservedHeavy = product("被预占但 stock 有货", "15.00", 3, 5, "SKU-STOCK-1",
                LocalDateTime.now(), ProductStatus.ON_SALE);
        product("售罄在售", "20.00", 0, 0, "SKU-STOCK-0", LocalDateTime.now(), ProductStatus.ON_SALE);
        Product fullyReserved = product("刚好被预占完", "25.00", 2, 2, "SKU-STOCK-2",
                LocalDateTime.now(), ProductStatus.ON_SALE);

        JsonNode body = feed("");
        assertThat(body.path("total").asLong()).isEqualTo(2);
        Set<String> names = new HashSet<>();
        for (JsonNode item : body.path("products")) {
            names.add(item.path("name").asText());
            if (item.path("id").asText().equals("P-" + reservedHeavy.getId())) {
                assertThat(item.path("stock").asInt()).isEqualTo(3);
            }
            if (item.path("id").asText().equals("P-" + fullyReserved.getId())) {
                assertThat(item.path("stock").asInt()).isEqualTo(2);
            }
        }
        assertThat(names).containsExactlyInAnyOrder("被预占但 stock 有货", "刚好被预占完");
    }

    @Test
    @DisplayName("无属性/无分类/无图片/无描述的商品仍返回兜底字段，不出现空属性对象")
    void feedFallbackFieldsForLegacyProducts() throws Exception {
        Category category = new Category();
        category.setName("水具");
        category.setParentId(Category.ROOT_PARENT_ID);
        category.setSort(0);
        category.setCreateTime(LocalDateTime.now());
        categoryMapper.insert(category);

        Product noAttributes = product("有分类无属性", "9.90", 1, 0, "SKU-FALLBACK-1",
                LocalDateTime.of(2026, 12, 1, 10, 0), ProductStatus.ON_SALE);
        noAttributes.setCategoryId(category.getId());
        noAttributes.setDescription("<p></p>");
        productMapper.updateById(noAttributes);
        ProductImage image = new ProductImage();
        image.setProductId(noAttributes.getId());
        image.setUrl("/api/uploads/fallback.png");
        image.setSort(0);
        productImageMapper.insert(image);

        Product noCategory = product("无分类无属性", "8.80", 1, 0, null,
                LocalDateTime.of(2026, 12, 2, 10, 0), ProductStatus.ON_SALE);
        noCategory.setCategoryId(null);
        noCategory.setDescription(null);
        noCategory.setSku(null);
        productMapper.updateById(noCategory);

        JsonNode body = feed("?size=10");
        JsonNode first = findById(body, "P-" + noAttributes.getId());
        assertThat(first).isNotNull();
        assertThat(first.path("category").asText()).isEqualTo("水具");
        assertThat(first.path("attributes").path("类目").asText()).isEqualTo("水具");
        assertThat(first.path("description").isNull()).isTrue();
        assertThat(first.path("images")).hasSize(1);
        assertThat(first.path("images").get(0).asText()).endsWith("/api/uploads/fallback.png");

        JsonNode second = findById(body, "P-" + noCategory.getId());
        assertThat(second).isNotNull();
        assertThat(second.path("category").asText()).isEqualTo("未分类");
        assertThat(second.path("attributes").path("类目").asText()).isEqualTo("未分类");
        assertThat(second.path("sku").asText()).isEqualTo("P-" + noCategory.getId());
        assertThat(second.path("description").isNull()).isTrue();
        assertThat(second.path("images")).isEmpty();
    }

    private JsonNode feed(String query) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/agent/feed" + query)
                        .header("Authorization", TOKEN).header("API-Version", VERSION))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private JsonNode findById(JsonNode body, String id) {
        for (JsonNode item : body.path("products")) {
            if (item.path("id").asText().equals(id)) {
                return item;
            }
        }
        return null;
    }

    private Product product(String name, String price, int stock, int reserved, String sku,
                            LocalDateTime createTime, ProductStatus status) {
        Product product = new Product();
        product.setName(name);
        product.setPrice(new BigDecimal(price));
        product.setStock(stock);
        product.setReservedStock(reserved);
        product.setSku(sku);
        product.setStatus(status);
        product.setCreateTime(createTime);
        productMapper.insert(product);
        return product;
    }
}
