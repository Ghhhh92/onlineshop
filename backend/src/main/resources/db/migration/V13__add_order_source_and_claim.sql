-- V13 Agent+ 阶段 4：订单来源、ACP 直扣库存与买家认领字段。
-- ACP 订单在 complete 时直接扣减 product.stock；Web 订单仍使用 reserved_stock。

ALTER TABLE customer_order ADD COLUMN source VARCHAR(10) NOT NULL DEFAULT 'WEB'
    COMMENT '订单来源：WEB / AGENT';
ALTER TABLE customer_order ADD COLUMN agent_customer_id BIGINT
    COMMENT '智能体订单原始客户ID，认领后仍保留用于审计';
ALTER TABLE customer_order ADD COLUMN claim_token_hash CHAR(64)
    COMMENT '订单认领 token 的 SHA-256，不保存明文';
ALTER TABLE customer_order ADD COLUMN claim_expires_at DATETIME
    COMMENT '认领链接过期时间';
ALTER TABLE customer_order ADD COLUMN claimed_at DATETIME
    COMMENT '买家在 Web 认领时间';

CREATE INDEX idx_order_claim_token ON customer_order (claim_token_hash);
CREATE INDEX idx_order_source_time ON customer_order (source, create_time);
