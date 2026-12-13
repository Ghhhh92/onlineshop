package com.onlineshop.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.onlineshop.common.ProductAttributes;
import com.onlineshop.dto.AgentChatResponse;
import com.onlineshop.dto.AgentRequests;
import com.onlineshop.entity.Product;
import com.onlineshop.enums.ProductStatus;
import com.onlineshop.mapper.ProductMapper;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 商家问答：先检索真实商品资料，再由国产模型基于资料回答；未配置或调用失败时使用规则回答。
 */
@Service
@RequiredArgsConstructor
public class AgentChatService {

    private final ProductMapper productMapper;
    private final AgentCatalogService catalog;
    private final DeepSeekChatClient chatClient;

    public AgentChatResponse answer(AgentRequests.ChatRequest request) {
        List<Product> products = findProducts(request);
        String question = request.question().trim();
        String context = productContext(products);
        String ruleAnswer = ruleAnswer(question, products);

        String modelAnswer = chatClient.chat(question, history(request), context);
        String answer = modelAnswer == null || modelAnswer.isBlank() ? ruleAnswer : modelAnswer;
        List<String> ids = products.stream().limit(3)
                .map(product -> AgentFeedService.productId(product.getId())).toList();
        return new AgentChatResponse(answer, ids);
    }

    private List<Product> findProducts(AgentRequests.ChatRequest request) {
        Set<Long> selected = new LinkedHashSet<>();
        if (request.context() != null && request.context().productId() != null
                && !request.context().productId().isBlank()) {
            Product specified = catalog.find(request.context().productId().trim());
            if (specified != null) {
                selected.add(specified.getId());
            }
        }

        String question = request.question().toLowerCase(Locale.ROOT);
        List<String> terms = keywords(question);
        List<Product> candidates = productMapper.selectList(Wrappers.<Product>lambdaQuery()
                .eq(Product::getStatus, ProductStatus.ON_SALE)
                .orderByDesc(Product::getCreateTime)
                .last("LIMIT 100"));
        candidates.stream()
                .filter(product -> matches(product, terms))
                .sorted(Comparator.comparingInt((Product product) -> score(product, terms)).reversed())
                .limit(3)
                .forEach(product -> selected.add(product.getId()));

        return selected.stream().map(productMapper::selectById)
                .filter(product -> product != null && product.getStatus() == ProductStatus.ON_SALE)
                .limit(3)
                .toList();
    }

    private List<AgentRequests.ChatMessage> history(AgentRequests.ChatRequest request) {
        if (request.context() == null || request.context().history() == null) {
            return List.of();
        }
        return request.context().history().stream()
                .filter(message -> message.role() != null && message.content() != null)
                .limit(10)
                .toList();
    }

    private boolean matches(Product product, List<String> terms) {
        if (terms.isEmpty()) {
            return false;
        }
        String haystack = searchable(product);
        return terms.stream().anyMatch(haystack::contains);
    }

    private int score(Product product, List<String> terms) {
        String haystack = searchable(product);
        return (int) terms.stream().filter(haystack::contains).count();
    }

    private String searchable(Product product) {
        return (product.getName() + " " + plain(product.getDescription()) + " "
                + product.getSku() + " " + product.getAttributes()).toLowerCase(Locale.ROOT);
    }

    private List<String> keywords(String question) {
        List<String> terms = new ArrayList<>();
        String cleaned = question.replaceAll("[\\p{Punct}\\s？?！!，,。.、：:；;（）()]+", " ").trim();
        for (String part : cleaned.split(" ")) {
            if (part.length() >= 2 && !isQuestionWord(part)) {
                terms.add(part);
            }
        }
        // 中文整句往往没有空格，补充常见商品词，避免整句无法匹配。
        for (String word : List.of("保温杯", "台灯", "杯子", "水具", "容量", "颜色", "尺寸",
                "规格", "价格", "库存", "材质", "不锈钢", "发货", "售后", "退款", "定制", "刻字")) {
            if (question.contains(word)) {
                terms.add(word);
            }
        }
        return terms.stream().distinct().toList();
    }

    private boolean isQuestionWord(String word) {
        return Set.of("这个", "那个", "可以", "多少钱", "有没有", "怎么样", "一下", "请问",
                "吗", "呢", "什么", "多少", "能不能", "是否").contains(word);
    }

    private String productContext(List<Product> products) {
        if (products.isEmpty()) {
            return "当前没有检索到明确相关的在售商品。不要编造商品参数、价格或库存。";
        }
        StringBuilder context = new StringBuilder("以下是商城当前真实商品资料，回答必须以此为准：\n");
        for (Product product : products) {
            int available = Math.max(0, product.getStock() - nullToZero(product.getReservedStock()));
            context.append("- id: ").append(AgentFeedService.productId(product.getId()))
                    .append("；名称: ").append(product.getName())
                    .append("；价格: ").append(product.getPrice()).append(" 元")
                    .append("；可售库存: ").append(available)
                    .append("；SKU: ").append(product.getSku())
                    .append("；属性: ").append(product.getAttributes())
                    .append("；描述: ").append(plain(product.getDescription())).append('\n');
        }
        context.append("商城规则：下单后在 Web 商城支付；客户可在开始发货前取消；")
                .append("已支付订单取消会记录模拟退款；收货后可在 Web 商城申请售后；")
                .append("具体发货时间、定制和刻字是否支持不能凭空承诺，需以商品说明或商家确认为准。");
        return context.toString();
    }

    private String ruleAnswer(String question, List<Product> products) {
        if (question.contains("售后") || question.contains("退款") || question.contains("退货")) {
            return "订单支付后，可在 Web 商城「我的订单」中对符合条件的商品提交售后申请并上传问题图片；"
                    + "商家处理后可查看结果。客户在开始发货前也可以取消订单，已支付订单取消会按商城规则记录退款。";
        }
        if (question.contains("发货") || question.contains("物流") || question.contains("多久到")) {
            return "订单支付后由商家确认、备货并填写物流单号，你可以在 Web 商城订单详情查看物流节点。"
                    + "具体发货和送达时间以商家实际安排及物流信息为准；如果商品页有特别说明，以商品说明为准。";
        }
        if (question.contains("定制") || question.contains("刻字")) {
            String customization = customizationInfo(products);
            if (customization != null) {
                return "商品资料里有相关说明：" + customization
                        + "。如果资料没有写清费用、工期或起订量，请让商家进一步确认。";
            }
            return "当前商品资料中没有明确标注可定制或刻字，我不能直接承诺可以制作；"
                    + "请提供商品 id 或名称，由商家进一步确认工艺、费用和工期。";
        }
        if (products.isEmpty()) {
            return "我暂时没有从在售商品中找到与问题明确对应的资料。你可以告诉我商品名称、编号或想了解的规格，"
                    + "我会按当前商品信息回答；价格和库存以下单时商城显示为准。";
        }

        Product product = products.get(0);
        int available = Math.max(0, product.getStock() - nullToZero(product.getReservedStock()));
        Map<String, Object> attributes = ProductAttributes.parse(product.getAttributes());
        StringBuilder answer = new StringBuilder();
        if (question.contains("多少钱") || question.contains("价格") || question.contains("贵")) {
            answer.append("「").append(product.getName()).append("」当前价格是 ")
                    .append(product.getPrice().setScale(2)).append(" 元，可售库存约 ")
                    .append(available).append(" 件");
        } else if (question.contains("库存") || question.contains("有货") || question.contains("现货")) {
            answer.append("「").append(product.getName()).append("」当前可售库存约 ")
                    .append(available).append(" 件，售价 ")
                    .append(product.getPrice().setScale(2)).append(" 元");
        } else {
            answer.append("「").append(product.getName()).append("」当前售价 ")
                    .append(product.getPrice().setScale(2)).append(" 元，可售库存 ")
                    .append(available).append(" 件");
        }
        if (!attributes.isEmpty()) {
            answer.append("，规格信息为：");
            attributes.forEach((key, value) -> answer.append(key).append(" ").append(value).append("；"));
        } else {
            answer.append("。");
        }
        String description = plain(product.getDescription());
        if (!description.isBlank() && (question.contains("材质") || question.contains("介绍")
                || question.contains("规格") || question.contains("怎么样"))) {
            answer.append(" 商品说明：").append(description, 0, Math.min(description.length(), 500));
        }
        answer.append(" 如需下单，可在商品信息中使用编号 ")
                .append(AgentFeedService.productId(product.getId())).append("。");
        return answer.toString();
    }

    private static int nullToZero(Integer value) {
        return value == null ? 0 : value;
    }

    /**
     * 在商品资料里找定制/刻字的原文，避免一律回答“不支持”。
     */
    private static String customizationInfo(List<Product> products) {
        for (Product product : products) {
            String text = product.getName() + " " + plain(product.getDescription()) + " " + product.getAttributes();
            if (text.contains("定制") || text.contains("刻字")) {
                String trimmed = text.replaceAll("\\s+", " ").trim();
                return trimmed.length() <= 220 ? trimmed : trimmed.substring(0, 220) + "…";
            }
        }
        return null;
    }

    private static String plain(String html) {
        return html == null || html.isBlank() ? "" : Jsoup.parse(html).text().trim();
    }
}
