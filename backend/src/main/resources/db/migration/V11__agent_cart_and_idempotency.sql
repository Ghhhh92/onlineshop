-- V11 Agent+ 阶段 2：智能体购物车与 POST 幂等响应记录。

CREATE TABLE agent_cart (
    id           BIGINT       AUTO_INCREMENT PRIMARY KEY,
    public_id    VARCHAR(64)  NOT NULL COMMENT '对外购物车标识',
    status       VARCHAR(20)  NOT NULL COMMENT 'ACTIVE / CANCELED',
    buyer_json   TEXT         COMMENT '买家信息快照',
    lines_json   TEXT         NOT NULL COMMENT '购物车行与金额快照（JSON）',
    expires_at   DATETIME     COMMENT '过期时间',
    create_time  DATETIME     NOT NULL,
    update_time  DATETIME     NOT NULL,
    cancel_time  DATETIME     COMMENT '取消时间',
    CONSTRAINT uk_agent_cart_public_id UNIQUE (public_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能体购物车';

CREATE INDEX idx_agent_cart_status_expires ON agent_cart (status, expires_at);

-- 同一个 Idempotency-Key 的 POST 重放原响应；请求指纹不一致时拒绝复用。
CREATE TABLE agent_idempotency (
    id              BIGINT       AUTO_INCREMENT PRIMARY KEY,
    idem_key        VARCHAR(255) NOT NULL COMMENT 'Idempotency-Key',
    request_method  VARCHAR(10)  NOT NULL,
    request_path    VARCHAR(255) NOT NULL,
    request_hash    CHAR(64)     NOT NULL COMMENT '规范化请求体 SHA-256',
    response_status INT          NOT NULL,
    response_body   TEXT         NOT NULL,
    create_time     DATETIME     NOT NULL,
    CONSTRAINT uk_agent_idem_key UNIQUE (idem_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能体接口幂等响应';
