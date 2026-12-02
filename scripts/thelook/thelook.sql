-- Fase 11-ter: schema thelook con 12 mesi del dataset pubblico TheLook eCommerce (fittizio, Google Looker).
-- Si esegue una volta come root, dopo prepara_thelook.py e la copia dei .tsv nel container:
--   docker exec -it mysql_9 mysql -uroot -p -e "SOURCE /var/lib/mysql-files/thelook/thelook.sql"
-- Rieseguirlo ricrea le tabelle da zero. L'applicazione legge lo schema in sola lettura (GRANT SELECT in fondo).
-- Nomi: le colonne che il progetto usa hanno i nomi del progetto (transaction_id, customer_id, list_price,
-- unit_cost, unit_price, units, province, address_line, business_date, sale_date); le altre quelli originali.
-- Importi in euro senza conversione; date spostate al periodo 01/12/2025 - 30/11/2026, orari in UTC.

CREATE DATABASE IF NOT EXISTS thelook CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE thelook;

DROP TABLE IF EXISTS events, inventory_items, order_items, orders, users, products, distribution_centers;

CREATE TABLE distribution_centers (
    id        INT          NOT NULL,
    name      VARCHAR(80)  NOT NULL,
    latitude  DOUBLE       NOT NULL,
    longitude DOUBLE       NOT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE products (
    id                     INT           NOT NULL,
    unit_cost              DECIMAL(10,2) NOT NULL,
    category               VARCHAR(60)   NOT NULL,
    name                   VARCHAR(300)  NULL,
    brand                  VARCHAR(80)   NULL,
    list_price             DECIMAL(10,2) NOT NULL,
    department             VARCHAR(20)   NOT NULL,
    sku                    VARCHAR(40)   NOT NULL,
    distribution_center_id INT           NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_products_category (category)
);

CREATE TABLE users (
    id             INT          NOT NULL,
    first_name     VARCHAR(60)  NOT NULL,
    last_name      VARCHAR(60)  NOT NULL,
    email          VARCHAR(120) NOT NULL,
    age            INT          NOT NULL,
    gender         CHAR(1)      NOT NULL,
    province       VARCHAR(80)  NOT NULL,
    address_line   VARCHAR(150) NOT NULL,
    postal_code    VARCHAR(20)  NULL,
    city           VARCHAR(80)  NULL,
    country        VARCHAR(40)  NOT NULL,
    latitude       DOUBLE       NOT NULL,
    longitude      DOUBLE       NOT NULL,
    traffic_source VARCHAR(20)  NOT NULL,
    created_at     DATETIME     NOT NULL,
    PRIMARY KEY (id)
);

CREATE TABLE orders (
    transaction_id INT         NOT NULL,
    customer_id    INT         NOT NULL,
    status         VARCHAR(20) NOT NULL,
    gender         CHAR(1)     NOT NULL,
    created_at     DATETIME    NOT NULL,
    business_date  DATE        NOT NULL,
    returned_at    DATETIME    NULL,
    shipped_at     DATETIME    NULL,
    delivered_at   DATETIME    NULL,
    units          INT         NOT NULL,
    PRIMARY KEY (transaction_id),
    INDEX ix_orders_date (business_date)
);

CREATE TABLE order_items (
    id                INT           NOT NULL,
    transaction_id    INT           NOT NULL,
    customer_id       INT           NOT NULL,
    product_id        INT           NOT NULL,
    inventory_item_id INT           NOT NULL,
    status            VARCHAR(20)   NOT NULL,
    created_at        DATETIME      NOT NULL,
    sale_date         DATE          NOT NULL,
    shipped_at        DATETIME      NULL,
    delivered_at      DATETIME      NULL,
    returned_at       DATETIME      NULL,
    unit_price        DECIMAL(10,2) NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_order_items_date (sale_date),
    INDEX ix_order_items_transaction (transaction_id)
);

CREATE TABLE inventory_items (
    id                             INT           NOT NULL,
    product_id                     INT           NOT NULL,
    created_at                     DATETIME      NOT NULL,
    sold_at                        DATETIME      NULL,
    unit_cost                      DECIMAL(10,2) NOT NULL,
    product_category               VARCHAR(60)   NOT NULL,
    product_name                   VARCHAR(300)  NULL,
    product_brand                  VARCHAR(80)   NULL,
    list_price                     DECIMAL(10,2) NOT NULL,
    product_department             VARCHAR(20)   NOT NULL,
    product_sku                    VARCHAR(40)   NOT NULL,
    product_distribution_center_id INT           NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_inventory_product (product_id)
);

CREATE TABLE events (
    id              INT          NOT NULL,
    customer_id     INT          NULL,
    sequence_number INT          NOT NULL,
    session_id      CHAR(36)     NOT NULL,
    created_at      DATETIME     NOT NULL,
    ip_address      VARCHAR(45)  NOT NULL,
    city            VARCHAR(80)  NULL,
    province        VARCHAR(80)  NULL,
    postal_code     VARCHAR(20)  NULL,
    browser         VARCHAR(20)  NOT NULL,
    traffic_source  VARCHAR(20)  NOT NULL,
    uri             VARCHAR(200) NOT NULL,
    event_type      VARCHAR(20)  NOT NULL,
    PRIMARY KEY (id),
    INDEX ix_events_funnel (created_at, session_id, traffic_source, event_type), -- funnel dell'assistente
    INDEX ix_events_session (session_id)
);

LOAD DATA INFILE '/var/lib/mysql-files/thelook/distribution_centers.tsv' INTO TABLE distribution_centers
    CHARACTER SET utf8mb4 IGNORE 1 LINES;
LOAD DATA INFILE '/var/lib/mysql-files/thelook/products.tsv' INTO TABLE products
    CHARACTER SET utf8mb4 IGNORE 1 LINES;
LOAD DATA INFILE '/var/lib/mysql-files/thelook/users.tsv' INTO TABLE users
    CHARACTER SET utf8mb4 IGNORE 1 LINES;
LOAD DATA INFILE '/var/lib/mysql-files/thelook/orders.tsv' INTO TABLE orders
    CHARACTER SET utf8mb4 IGNORE 1 LINES;
LOAD DATA INFILE '/var/lib/mysql-files/thelook/order_items.tsv' INTO TABLE order_items
    CHARACTER SET utf8mb4 IGNORE 1 LINES;
LOAD DATA INFILE '/var/lib/mysql-files/thelook/inventory_items.tsv' INTO TABLE inventory_items
    CHARACTER SET utf8mb4 IGNORE 1 LINES;
LOAD DATA INFILE '/var/lib/mysql-files/thelook/events.tsv' INTO TABLE events
    CHARACTER SET utf8mb4 IGNORE 1 LINES;

-- Statistiche aggiornate: la pagina Dati grezzi mostra le righe stimate da information_schema
ANALYZE TABLE distribution_centers, products, users, orders, order_items, inventory_items, events;

GRANT SELECT ON thelook.* TO 'retail'@'%';

-- Controllo: le righe devono coincidere con quelle stampate da prepara_thelook.py
SELECT 'distribution_centers' AS tabella, COUNT(*) AS righe FROM distribution_centers
UNION ALL SELECT 'products', COUNT(*) FROM products
UNION ALL SELECT 'orders', COUNT(*) FROM orders
UNION ALL SELECT 'order_items', COUNT(*) FROM order_items
UNION ALL SELECT 'users', COUNT(*) FROM users
UNION ALL SELECT 'inventory_items', COUNT(*) FROM inventory_items
UNION ALL SELECT 'events', COUNT(*) FROM events;
