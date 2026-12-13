package com.onlineshop.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 商品结构化属性的 JSON 读写。属性用于商品 feed 和自然语言检索。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
public final class ProductAttributes {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final TypeReference<Map<String, Object>> TYPE = new TypeReference<>() {
    };

    private ProductAttributes() {
    }

    /**
     * 属性转成 JSON；没有属性时返回 null。
     */
    public static String write(Map<String, Object> attributes) {
        if (attributes == null || attributes.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(attributes);
        } catch (JsonProcessingException e) {
            throw new BizException("商品属性格式不正确");
        }
    }

    /**
     * JSON 转属性；为空或历史数据格式不正确时返回空对象，不影响商品展示。
     */
    public static Map<String, Object> parse(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, TYPE);
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    /**
     * 去掉空键和空值后的属性副本，保持输入顺序。
     */
    public static Map<String, Object> clean(Map<String, Object> attributes) {
        if (attributes == null || attributes.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        attributes.forEach((key, value) -> {
            if (key == null || key.isBlank() || value == null) {
                return;
            }
            if (value instanceof String text && text.isBlank()) {
                return;
            }
            result.put(key.trim(), value);
        });
        return result;
    }
}
