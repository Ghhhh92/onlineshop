package com.onlineshop.controller;

import com.onlineshop.entity.Product;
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
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 卖家发布商品时维护 SKU 和结构化属性，原有发布流程保持可用。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProductSkuTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockHttpSession seller;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM product_image");
        jdbcTemplate.update("DELETE FROM product");
        seller = (MockHttpSession) mockMvc.perform(post("/api/seller/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    @Test
    @DisplayName("发布商品可以填写 SKU 和属性，并在商品信息中返回")
    void publishWithSkuAndAttributes() throws Exception {
        mockMvc.perform(post("/api/product/publish").session(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"保温杯","price":89.00,"stock":5,"sku":"SKU-CUP-500",
                                 "attributes":{"颜色":"黑","容量":"500ml"}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sku").value("SKU-CUP-500"))
                .andExpect(jsonPath("$.data.attributes.容量").value("500ml"));

        Product saved = productMapper.selectBySku("SKU-CUP-500");
        assertThat(saved).isNotNull();
        assertThat(saved.getAttributes()).contains("500ml");
    }

    @Test
    @DisplayName("不填 SKU 时自动生成 P-{id}")
    void autoGenerateSku() throws Exception {
        mockMvc.perform(post("/api/product/publish").session(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"台灯\",\"price\":10,\"stock\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sku").isNotEmpty());

        Long id = jdbcTemplate.queryForObject("SELECT id FROM product WHERE name = '台灯'", Long.class);
        String sku = jdbcTemplate.queryForObject("SELECT sku FROM product WHERE name = '台灯'", String.class);
        assertThat(sku).isEqualTo("P-" + id);
    }

    @Test
    @DisplayName("重复 SKU 和超过 50 字符的 SKU 被拒绝")
    void invalidSkuRejected() throws Exception {
        publish("SKU-DUP").andExpect(status().isOk());

        publish("SKU-DUP")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("SKU 已存在"));

        mockMvc.perform(post("/api/product/publish").session(seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"长SKU\",\"price\":10,\"stock\":1,\"sku\":\"" + "S".repeat(51) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    private org.springframework.test.web.servlet.ResultActions publish(String sku) throws Exception {
        return mockMvc.perform(post("/api/product/publish").session(seller)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"商品" + sku + "\",\"price\":10,\"stock\":1,\"sku\":\"" + sku + "\"}"));
    }
}
