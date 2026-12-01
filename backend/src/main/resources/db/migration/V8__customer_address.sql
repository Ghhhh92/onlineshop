CREATE TABLE customer_address (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    receiver_name VARCHAR(100) NOT NULL,
    phone VARCHAR(32) NOT NULL,
    region VARCHAR(150) NOT NULL,
    detail VARCHAR(255) NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    create_time DATETIME NOT NULL,
    update_time DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_customer_address ON customer_address (customer_id, is_default, id);

-- V7 in main adds the payment columns. Add the address snapshot here for installed V7 databases.
ALTER TABLE customer_order ADD COLUMN receiver_name VARCHAR(100);
ALTER TABLE customer_order ADD COLUMN receiver_phone VARCHAR(32);
ALTER TABLE customer_order ADD COLUMN receiver_address VARCHAR(406);
