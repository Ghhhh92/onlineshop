ALTER TABLE customer_order ADD COLUMN logistics_company VARCHAR(100);
ALTER TABLE customer_order ADD COLUMN tracking_no VARCHAR(100);

CREATE TABLE order_logistics_node (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    status VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL,
    node_time DATETIME NOT NULL,
    create_time DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_logistics_order ON order_logistics_node (order_id, node_time, id);

CREATE TABLE after_sale (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    after_sale_no VARCHAR(32) NOT NULL,
    order_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    customer_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    images TEXT NOT NULL,
    status VARCHAR(20) NOT NULL,
    result_type VARCHAR(20),
    result_remark VARCHAR(1000),
    refund_amount DECIMAL(12,2),
    return_tracking_no VARCHAR(100),
    create_time DATETIME NOT NULL,
    finish_time DATETIME,
    CONSTRAINT uk_after_sale_no UNIQUE (after_sale_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_after_sale_order ON after_sale (order_id, order_item_id);
CREATE INDEX idx_after_sale_customer ON after_sale (customer_id, create_time, id);
