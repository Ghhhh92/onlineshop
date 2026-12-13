-- V10 Agent+ 阶段 1：商品 SKU 与结构化属性。
-- 可下单的变体由卖家分别发布为独立商品，每件商品有独立 SKU 和结算 id。

ALTER TABLE product ADD COLUMN sku VARCHAR(50) COMMENT '商品SKU，唯一';
ALTER TABLE product ADD COLUMN attributes TEXT COMMENT '结构化属性，JSON 对象';

-- 历史商品补齐 SKU，保证已有商品都能进入 feed 和结算链路。
UPDATE product SET sku = CONCAT('P-', id) WHERE sku IS NULL OR sku = '';

CREATE UNIQUE INDEX uk_product_sku ON product (sku);
