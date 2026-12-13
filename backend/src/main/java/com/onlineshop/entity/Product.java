package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.onlineshop.enums.ProductStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品，对应 product 表。
 *
 * @author 李帆
 * @date 2026-10-11
 */
@Data
@TableName("product")
public class Product {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 商品名称 */
    private String name;

    /** 商品描述，选填 */
    private String description;

    /** 封面图片地址（第一张图片），没有图片时为空；全部图片在 product_image 表 */
    private String image;

    /** 价格，单位元，两位小数 */
    private BigDecimal price;

    /** 库存数量，减到 0 时自动下架 */
    private Integer stock;

    /** 已预占库存（挑战需求 C）：下单预占，取消 / 超时释放，交易完成时转为实际扣减 */
    private Integer reservedStock;

    /** 商品 SKU，唯一；可下单的颜色、尺寸等变体分别发布为独立商品 */
    private String sku;

    /** 结构化属性，JSON 对象，例如 {"颜色":"黑","容量":"500ml"} */
    private String attributes;

    /** 所属二级类别 id，为空表示未分类 */
    private Long categoryId;

    /** 商品状态，在库里存枚举名（ON_SALE / FROZEN / DELISTED） */
    private ProductStatus status;

    /** 发布时间 */
    private LocalDateTime createTime;

    /** 成交时间，交易成功下架时记录 */
    private LocalDateTime finishTime;
}
