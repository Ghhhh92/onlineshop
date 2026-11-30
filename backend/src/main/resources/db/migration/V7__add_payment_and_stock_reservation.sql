-- V7 挑战需求 C：支付、退款与库存预占（高佳豪负责，地址/物流/售后见 V8、V9）

-- 库存预占：下单时按明细预占，取消 / 超时释放，交易完成时转为实际扣减。
-- 可用库存 = stock - reserved_stock，商品接口按可用库存展示。
ALTER TABLE product ADD COLUMN reserved_stock INT NOT NULL DEFAULT 0 COMMENT '已预占库存';

-- 订单支付信息
ALTER TABLE customer_order ADD COLUMN pay_method VARCHAR(20) COMMENT '支付方式：BANK_CARD / CREDIT_CARD / ALIPAY / WECHAT';
ALTER TABLE customer_order ADD COLUMN pay_time DATETIME COMMENT '支付成功时间';

-- 支付单：一次支付尝试一条记录，失败后重新发起会生成新的支付单
CREATE TABLE order_payment (
    id           BIGINT        AUTO_INCREMENT PRIMARY KEY,
    payment_no   VARCHAR(32)   NOT NULL COMMENT '支付单号',
    order_id     BIGINT        NOT NULL COMMENT '订单ID',
    method       VARCHAR(20)   NOT NULL COMMENT '支付方式',
    amount       DECIMAL(12,2) NOT NULL COMMENT '支付金额',
    status       VARCHAR(20)   NOT NULL COMMENT '状态：INIT待支付 / SUCCESS成功 / FAILED失败',
    pay_time     DATETIME      COMMENT '支付成功时间',
    create_time  DATETIME      NOT NULL COMMENT '创建时间',
    CONSTRAINT uk_payment_no UNIQUE (payment_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单支付单';

CREATE INDEX idx_payment_order ON order_payment (order_id, create_time);

-- 退款记录：取消已支付订单、售后退款都写一条，用于对账
CREATE TABLE order_refund (
    id           BIGINT        AUTO_INCREMENT PRIMARY KEY,
    refund_no    VARCHAR(32)   NOT NULL COMMENT '退款单号',
    order_id     BIGINT        NOT NULL COMMENT '订单ID',
    after_sale_id BIGINT       COMMENT '售后申请ID，取消订单退款时为空',
    amount       DECIMAL(12,2) NOT NULL COMMENT '退款金额',
    status       VARCHAR(20)   NOT NULL COMMENT '状态：SUCCESS成功 / FAILED失败',
    refund_time  DATETIME      NOT NULL COMMENT '退款时间',
    create_time  DATETIME      NOT NULL COMMENT '创建时间',
    CONSTRAINT uk_refund_no UNIQUE (refund_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单退款记录';

CREATE INDEX idx_refund_order ON order_refund (order_id, create_time);
