-- V12 Agent+ 阶段 3：结算会话。订单仍写入原有 customer_order / customer_order_item。

CREATE TABLE agent_checkout_session (
    id             BIGINT       AUTO_INCREMENT PRIMARY KEY,
    public_id      VARCHAR(80)  NOT NULL COMMENT '对外结算会话标识',
    status         VARCHAR(20)  NOT NULL COMMENT 'IN_PROGRESS / COMPLETED / CANCELED',
    buyer_json     TEXT         COMMENT '买家信息快照',
    lines_json     TEXT         NOT NULL COMMENT '结算行、单价与金额快照（JSON）',
    total_amount   BIGINT       NOT NULL COMMENT '商品总额，单位分',
    customer_id    BIGINT       COMMENT '落到 Web 订单系统的客户ID',
    order_id       BIGINT       COMMENT '完成后生成的原商城订单ID',
    order_no       VARCHAR(32)  COMMENT '完成后生成的原商城订单号',
    create_time    DATETIME     NOT NULL,
    update_time    DATETIME     NOT NULL,
    complete_time  DATETIME     COMMENT '完成时间',
    cancel_time    DATETIME     COMMENT '取消时间',
    CONSTRAINT uk_agent_checkout_public_id UNIQUE (public_id),
    CONSTRAINT uk_agent_checkout_order_id UNIQUE (order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能体结算会话';

CREATE INDEX idx_agent_checkout_status ON agent_checkout_session (status, update_time);
