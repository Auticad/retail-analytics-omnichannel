-- V5: modello dati omnicanale (fase 3).
-- Aggiunge il canale online come negozio virtuale WEB01, varianti, assortimenti, scontrini,
-- ingressi, funnel online, clienti, pagamenti e import; estende calendario e prodotto.

-- ---------------------------------------------------------------- canale e negozio online
ALTER TABLE store ADD COLUMN channel VARCHAR(10) NOT NULL DEFAULT 'STORE';

INSERT INTO district (code, name, manager) VALUES ('D04', 'Online', 'Sara Galli');

-- sqm = 0: il negozio online non ha superficie e resta fuori dai KPI al metro quadro
INSERT INTO store (code, name, city, province, district_id, sqm, opened_on, active, channel)
SELECT 'WEB01', 'Negozio online', 'Milano', 'MI', d.id, 0, DATE('2025-01-01'), 1, 'ONLINE'
FROM district d
WHERE d.code = 'D04';

-- ---------------------------------------------------------------- catalogo
ALTER TABLE product
    ADD COLUMN brand       VARCHAR(40) NULL,
    ADD COLUMN subcategory VARCHAR(60) NULL,
    ADD COLUMN season      VARCHAR(12) NULL,
    ADD COLUMN launch_date DATE        NULL,
    ADD COLUMN status      VARCHAR(16) NOT NULL DEFAULT 'ATTIVO';

-- Variante = taglia e colore: è il livello a cui le casse registrano le vendite
CREATE TABLE product_variant (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    product_id BIGINT      NOT NULL,
    sku        VARCHAR(40) NOT NULL,
    ean        CHAR(13)    NOT NULL,
    size_label VARCHAR(10) NOT NULL,
    color      VARCHAR(30) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_variant_sku UNIQUE (sku),
    CONSTRAINT uk_variant_ean UNIQUE (ean),
    CONSTRAINT fk_variant_product FOREIGN KEY (product_id) REFERENCES product (id)
);

-- Una variante "taglia unica" per ogni articolo già presente, con EAN-13 interno (prefisso 200).
-- La cifra di controllo segue la regola EAN: pesi 1 e 3 alternati, complemento a 10.
INSERT INTO product_variant (product_id, sku, ean, size_label, color)
SELECT x.id,
       CONCAT(x.sku, '-UNICA'),
       CONCAT(x.code12,
              MOD(10 - MOD(  CAST(SUBSTRING(x.code12, 1, 1) AS UNSIGNED)
                           + CAST(SUBSTRING(x.code12, 3, 1) AS UNSIGNED)
                           + CAST(SUBSTRING(x.code12, 5, 1) AS UNSIGNED)
                           + CAST(SUBSTRING(x.code12, 7, 1) AS UNSIGNED)
                           + CAST(SUBSTRING(x.code12, 9, 1) AS UNSIGNED)
                           + CAST(SUBSTRING(x.code12, 11, 1) AS UNSIGNED)
                           + 3 * (  CAST(SUBSTRING(x.code12, 2, 1) AS UNSIGNED)
                                  + CAST(SUBSTRING(x.code12, 4, 1) AS UNSIGNED)
                                  + CAST(SUBSTRING(x.code12, 6, 1) AS UNSIGNED)
                                  + CAST(SUBSTRING(x.code12, 8, 1) AS UNSIGNED)
                                  + CAST(SUBSTRING(x.code12, 10, 1) AS UNSIGNED)
                                  + CAST(SUBSTRING(x.code12, 12, 1) AS UNSIGNED)), 10), 10)),
       'UNICA',
       'Standard'
FROM (SELECT p.id, p.sku, CONCAT('200', LPAD(p.id, 9, '0')) AS code12 FROM product p) x;

-- Articoli presenti in ciascun negozio
CREATE TABLE store_assortment (
    store_id   BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    PRIMARY KEY (store_id, product_id),
    CONSTRAINT fk_assortment_store FOREIGN KEY (store_id) REFERENCES store (id),
    CONSTRAINT fk_assortment_product FOREIGN KEY (product_id) REFERENCES product (id)
);

INSERT INTO store_assortment (store_id, product_id)
SELECT s.id, p.id FROM store s CROSS JOIN product p;

-- ---------------------------------------------------------------- clienti
CREATE TABLE customer (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    first_name      VARCHAR(60)  NULL,
    last_name       VARCHAR(60)  NULL,
    email           VARCHAR(120) NULL,
    address_line    VARCHAR(120) NULL,
    postal_code     VARCHAR(10)  NULL,
    city            VARCHAR(60)  NULL,
    province        VARCHAR(2)   NULL,
    privacy_consent TINYINT(1)   NOT NULL DEFAULT 0,
    loyalty_card    VARCHAR(20)  NULL,
    created_at      DATETIME     NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_customer_loyalty UNIQUE (loyalty_card)
);

-- ---------------------------------------------------------------- scontrini e righe
-- Scontrino (negozio) od ordine (online). source: LEGACY, SEED (generatore), POS (cassa
-- Thymeleaf o API), SHOP (cassa e negozio online React), CSV (import dei negozi)
CREATE TABLE sales_transaction (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    store_id           BIGINT        NOT NULL,
    channel            VARCHAR(10)   NOT NULL,
    transaction_number VARCHAR(30)   NOT NULL,
    business_date      DATE          NOT NULL,
    created_at         DATETIME      NOT NULL,
    register_code      VARCHAR(10)   NULL,
    operator_code      VARCHAR(20)   NULL,
    customer_id        BIGINT        NULL,
    payment_method     VARCHAR(10)   NOT NULL,
    status             VARCHAR(12)   NOT NULL,
    source             VARCHAR(10)   NOT NULL,
    units              INT           NOT NULL,
    total_amount       DECIMAL(12,2) NOT NULL,
    legacy_sale_id     BIGINT        NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_transaction_number UNIQUE (transaction_number),
    CONSTRAINT fk_transaction_store FOREIGN KEY (store_id) REFERENCES store (id),
    CONSTRAINT fk_transaction_customer FOREIGN KEY (customer_id) REFERENCES customer (id),
    INDEX ix_transaction_date (business_date),
    INDEX ix_transaction_store_date (store_id, business_date)
);

ALTER TABLE sale
    ADD COLUMN transaction_id  BIGINT        NULL,
    ADD COLUMN variant_id      BIGINT        NULL,
    ADD COLUMN list_price      DECIMAL(10,2) NULL,
    ADD COLUMN discount_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN price_reason    VARCHAR(80)   NULL;

-- Le vendite esistenti diventano scontrini di una riga ciascuno
INSERT INTO sales_transaction (store_id, channel, transaction_number, business_date, created_at,
                               payment_method, status, source, units, total_amount, legacy_sale_id)
SELECT sa.store_id, 'STORE', CONCAT('L-', LPAD(sa.id, 12, '0')), sa.sale_date,
       TIMESTAMP(sa.sale_date, '12:00:00'), 'CARD', 'COMPLETED', 'LEGACY', sa.quantity, sa.amount, sa.id
FROM sale sa;

UPDATE sale sa
JOIN sales_transaction t ON t.legacy_sale_id = sa.id
JOIN product p ON p.id = sa.product_id
JOIN product_variant v ON v.product_id = p.id
SET sa.transaction_id  = t.id,
    sa.variant_id      = v.id,
    sa.list_price      = p.list_price,
    sa.discount_amount = GREATEST(0, (p.list_price - sa.unit_price) * sa.quantity);

ALTER TABLE sales_transaction DROP COLUMN legacy_sale_id;

-- Da qui nessuna riga di vendita può esistere senza scontrino e senza prezzo di listino
ALTER TABLE sale
    MODIFY transaction_id BIGINT NOT NULL,
    MODIFY list_price DECIMAL(10,2) NOT NULL,
    ADD CONSTRAINT fk_sale_transaction FOREIGN KEY (transaction_id) REFERENCES sales_transaction (id),
    ADD CONSTRAINT fk_sale_variant FOREIGN KEY (variant_id) REFERENCES product_variant (id);

-- ---------------------------------------------------------------- pagamenti
-- Carrello della cassa o del negozio online: con la carta resta in attesa (PENDING) e diventa
-- scontrino solo dopo l'esito positivo del pagamento
CREATE TABLE checkout (
    id             CHAR(36)      NOT NULL,
    store_id       BIGINT        NOT NULL,
    channel        VARCHAR(10)   NOT NULL,
    business_date  DATE          NOT NULL,
    created_at     DATETIME      NOT NULL,
    register_code  VARCHAR(10)   NULL,
    operator_code  VARCHAR(20)   NULL,
    customer_id    BIGINT        NULL,
    web_session_id CHAR(36)      NULL,
    total_amount   DECIMAL(12,2) NOT NULL,
    status         VARCHAR(12)   NOT NULL,
    transaction_id BIGINT        NULL,
    updated_at     DATETIME      NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_checkout_store FOREIGN KEY (store_id) REFERENCES store (id),
    CONSTRAINT fk_checkout_transaction FOREIGN KEY (transaction_id) REFERENCES sales_transaction (id)
);

-- Righe del carrello in attesa: copiate nella tabella sale quando il pagamento è approvato
CREATE TABLE checkout_line (
    checkout_id     CHAR(36)      NOT NULL,
    line_no         INT           NOT NULL,
    product_id      BIGINT        NOT NULL,
    variant_id      BIGINT        NULL,
    quantity        INT           NOT NULL,
    list_price      DECIMAL(10,2) NOT NULL,
    unit_price      DECIMAL(10,2) NOT NULL,
    amount          DECIMAL(12,2) NOT NULL,
    cost_amount     DECIMAL(12,2) NOT NULL,
    discount_amount DECIMAL(12,2) NOT NULL,
    price_reason    VARCHAR(80)   NULL,
    PRIMARY KEY (checkout_id, line_no),
    CONSTRAINT fk_checkout_line_checkout FOREIGN KEY (checkout_id) REFERENCES checkout (id),
    CONSTRAINT fk_checkout_line_product FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT fk_checkout_line_variant FOREIGN KEY (variant_id) REFERENCES product_variant (id)
);

-- Esito del pagamento. Nessuna colonna per il numero della carta: il backend non lo riceve mai
CREATE TABLE payment (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    checkout_id        CHAR(36)      NULL,
    transaction_id     BIGINT        NULL,
    method             VARCHAR(10)   NOT NULL,
    amount             DECIMAL(12,2) NOT NULL,
    outcome            VARCHAR(10)   NOT NULL,
    provider_reference VARCHAR(60)   NULL,
    decline_reason     VARCHAR(80)   NULL,
    cash_received      DECIMAL(12,2) NULL,
    change_given       DECIMAL(12,2) NULL,
    created_at         DATETIME      NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_reference UNIQUE (provider_reference),
    CONSTRAINT fk_payment_checkout FOREIGN KEY (checkout_id) REFERENCES checkout (id),
    CONSTRAINT fk_payment_transaction FOREIGN KEY (transaction_id) REFERENCES sales_transaction (id)
);

-- ---------------------------------------------------------------- ingressi e funnel online
CREATE TABLE store_traffic (
    store_id      BIGINT  NOT NULL,
    business_date DATE    NOT NULL,
    hour_of_day   TINYINT NOT NULL,
    visitors      INT     NOT NULL,
    PRIMARY KEY (store_id, business_date, hour_of_day),
    CONSTRAINT fk_traffic_store FOREIGN KEY (store_id) REFERENCES store (id)
);

-- Sessioni ed eventi reali del negozio online simulato
CREATE TABLE web_session (
    id            CHAR(36)     NOT NULL,
    started_at    DATETIME     NOT NULL,
    business_date DATE         NOT NULL,
    user_agent    VARCHAR(200) NULL,
    PRIMARY KEY (id),
    INDEX ix_web_session_date (business_date)
);

CREATE TABLE web_event (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    session_id  CHAR(36)    NOT NULL,
    event_type  VARCHAR(20) NOT NULL,
    product_id  BIGINT      NULL,
    occurred_at DATETIME    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_web_event_session FOREIGN KEY (session_id) REFERENCES web_session (id),
    INDEX ix_web_event_type_time (event_type, occurred_at)
);

-- Storico del funnel online aggregato per giorno (evita decine di milioni di eventi)
CREATE TABLE web_funnel_daily (
    business_date DATE NOT NULL,
    sessions      INT  NOT NULL,
    product_views INT  NOT NULL,
    add_to_cart   INT  NOT NULL,
    checkouts     INT  NOT NULL,
    payments      INT  NOT NULL,
    orders        INT  NOT NULL,
    PRIMARY KEY (business_date)
);

-- ---------------------------------------------------------------- import dei CSV (fase 8)
CREATE TABLE import_batch (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    file_name     VARCHAR(200) NOT NULL,
    file_hash     CHAR(64)     NOT NULL,
    store_id      BIGINT       NULL,
    business_date DATE         NULL,
    rows_loaded   INT          NOT NULL,
    rows_rejected INT          NOT NULL,
    imported_at   DATETIME     NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_import_hash UNIQUE (file_hash)
);

-- ---------------------------------------------------------------- dati di esempio generati
CREATE TABLE sample_data_run (
    id           BIGINT   NOT NULL AUTO_INCREMENT,
    seed         BIGINT   NOT NULL,
    scale        DOUBLE   NOT NULL,
    start_date   DATE     NOT NULL,
    end_date     DATE     NOT NULL,
    transactions BIGINT   NOT NULL,
    sale_rows    BIGINT   NOT NULL,
    generated_at DATETIME NOT NULL,
    PRIMARY KEY (id)
);

-- ---------------------------------------------------------------- calendario 2027
INSERT INTO dim_date (date_key, date_value, year_number, quarter_number, month_number, month_name,
                      month_label, month_start, weekday_number, weekday_name, is_weekend)
SELECT CAST(DATE_FORMAT(cal.dt, '%Y%m%d') AS UNSIGNED),
       cal.dt,
       YEAR(cal.dt),
       QUARTER(cal.dt),
       MONTH(cal.dt),
       ELT(MONTH(cal.dt), 'Gennaio', 'Febbraio', 'Marzo', 'Aprile', 'Maggio', 'Giugno',
                          'Luglio', 'Agosto', 'Settembre', 'Ottobre', 'Novembre', 'Dicembre'),
       DATE_FORMAT(cal.dt, '%Y-%m'),
       DATE_SUB(cal.dt, INTERVAL DAYOFMONTH(cal.dt) - 1 DAY),
       WEEKDAY(cal.dt) + 1,
       ELT(WEEKDAY(cal.dt) + 1, 'Lunedì', 'Martedì', 'Mercoledì', 'Giovedì', 'Venerdì', 'Sabato', 'Domenica'),
       IF(WEEKDAY(cal.dt) >= 5, 1, 0)
FROM (
    SELECT DATE_ADD(DATE('2027-01-01'), INTERVAL (u.n + t.n * 10 + h.n * 100) DAY) AS dt
    FROM       (SELECT 0 AS n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
                UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) u
    CROSS JOIN (SELECT 0 AS n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
                UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8 UNION ALL SELECT 9) t
    CROSS JOIN (SELECT 0 AS n UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3) h
) cal
WHERE cal.dt <= DATE('2027-12-31');
