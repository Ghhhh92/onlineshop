package com.onlineshop.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.onlineshop.dto.AgentFeedItem;
import com.onlineshop.dto.AgentFeedResponse;
import com.onlineshop.dto.ProductInfo;
import com.onlineshop.entity.Category;
import com.onlineshop.entity.Product;
import com.onlineshop.mapper.CategoryMapper;
import com.onlineshop.mapper.ProductMapper;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Agent+ 阶段 1：把在售商品转换为 ACP 商品 feed。
 * 金额使用整数分，库存使用 direct 口径的 product.stock，描述转为纯文本。
 *
 * @author 高佳豪
 * @date 2026-12-12
 */
@Service
@RequiredArgsConstructor
public class AgentFeedService {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private final ProductMapper productMapper;
    private final CategoryMapper categoryMapper;
    private final ProductInfoAssembler productInfoAssembler;
    private final AgentUrls urls;

    public AgentFeedResponse feed(int page, int size) {
        Page<Product> result = productMapper.selectAgentFeedPage(new Page<>(page, size));
        List<ProductInfo> products = productInfoAssembler.toInfos(result.getRecords());
        Map<Long, String> categories = categoryNames(products);
        List<AgentFeedItem> items = products.stream()
                .map(product -> toItem(product, categories))
                .toList();
        return new AgentFeedResponse(page, size, result.getTotal(), items);
    }

    private AgentFeedItem toItem(ProductInfo product, Map<Long, String> categories) {
        String id = productId(product.id());
        String sku = product.sku() == null || product.sku().isBlank() ? id : product.sku();
        String category = product.categoryId() == null
                ? "未分类"
                : categories.getOrDefault(product.categoryId(), "未分类");
        List<String> imageUrls = product.images().isEmpty() && product.image() != null
                ? List.of(product.image())
                : product.images();
        List<String> images = imageUrls.stream()
                .map(urls::absolute)
                .filter(url -> url != null)
                .toList();
        // 平台检索依赖 attributes；历史商品可能没有结构化属性，至少补一个类目，避免空对象导致商品“看不见”。
        Map<String, Object> attributes = product.attributes() == null || product.attributes().isEmpty()
                ? Map.of("类目", category)
                : product.attributes();
        String createdAt = utc(product.createTime());
        return new AgentFeedItem(id, sku, product.name(), toCents(product),
                product.stock() == null ? 0 : product.stock(),
                category, plainText(product.description()), images, attributes,
                createdAt, createdAt);
    }

    public static String productId(Long databaseId) {
        return "P-" + databaseId;
    }

    public static long toCents(ProductInfo product) {
        return product.price().movePointRight(2).longValueExact();
    }

    private Map<Long, String> categoryNames(List<ProductInfo> products) {
        List<Long> ids = products.stream()
                .map(ProductInfo::categoryId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return categoryMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
    }

    private String plainText(String html) {
        if (html == null || html.isBlank()) {
            return null;
        }
        String text = Jsoup.parse(html).text().trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * 数据库时间按东八区保存，协议要求 UTC。
     */
    public static String utc(LocalDateTime time) {
        return time == null ? null
                : time.atZone(SHANGHAI).withZoneSameInstant(ZoneOffset.UTC).toInstant().toString();
    }
}
