CREATE TABLE store (
    id   BIGINT      NOT NULL AUTO_INCREMENT,
    code VARCHAR(10) NOT NULL,
    name VARCHAR(80) NOT NULL,
    city VARCHAR(60) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_store_code UNIQUE (code)
);

CREATE TABLE product (
    id         BIGINT        NOT NULL AUTO_INCREMENT,
    sku        VARCHAR(20)   NOT NULL,
    name       VARCHAR(100)  NOT NULL,
    category   VARCHAR(60)   NOT NULL,
    list_price DECIMAL(10,2) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_product_sku UNIQUE (sku),
    CONSTRAINT ck_product_price CHECK (list_price > 0)
);

CREATE TABLE sales_transaction (
    id                 BIGINT      NOT NULL AUTO_INCREMENT,
    store_id           BIGINT      NOT NULL,
    transaction_number VARCHAR(30) NOT NULL,
    sold_at            DATETIME    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_transaction_number UNIQUE (transaction_number),
    CONSTRAINT fk_transaction_store FOREIGN KEY (store_id) REFERENCES store (id)
);

CREATE TABLE transaction_line (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    transaction_id BIGINT        NOT NULL,
    product_id     BIGINT        NOT NULL,
    quantity       INT           NOT NULL,
    unit_price     DECIMAL(10,2) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_line_quantity CHECK (quantity > 0),
    CONSTRAINT ck_line_price CHECK (unit_price >= 0),
    CONSTRAINT fk_line_transaction FOREIGN KEY (transaction_id) REFERENCES sales_transaction (id),
    CONSTRAINT fk_line_product FOREIGN KEY (product_id) REFERENCES product (id)
);
