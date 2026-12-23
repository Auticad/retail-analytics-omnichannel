-- V14 (fase 16): fotografia giornaliera delle proposte di assortimento e del margine di stagione, e viste per
-- Power BI su previsioni, giacenze, resi, assortimento e saldi.
-- Il motore di assortimento calcola a richiesta; Power BI importa tabelle. L'applicazione riempie queste due
-- tabelle ogni mattina, dopo giacenze e resi (FotografiaAssortimento). Le viste esistenti non cambiano.

CREATE TABLE assortment_proposal (
    snapshot_date             DATE          NOT NULL,      -- giorno di valutazione
    action                    VARCHAR(16)   NOT NULL,
    store_id                  BIGINT        NOT NULL,
    sku                       VARCHAR(40)   NOT NULL,      -- variante per il riordino, articolo per lo sconto
    product_id                BIGINT        NOT NULL,
    variant_id                BIGINT        NULL,          -- solo per il riordino
    stock_date                DATE          NOT NULL,      -- lunedì della giacenza usata
    priority                  VARCHAR(8)    NOT NULL,
    season                    VARCHAR(12)   NULL,
    phase                     VARCHAR(12)   NULL,
    on_hand                   INT           NOT NULL,
    sold_8_weeks              INT           NOT NULL,
    coverage_weeks            DECIMAL(10,2) NULL,
    order_quantity            INT           NULL,
    discount_percent          INT           NULL,
    list_price                DECIMAL(10,2) NULL,
    discounted_price          DECIMAL(10,2) NULL,
    margin_after_discount_pct DECIMAL(10,2) NULL,          -- percentuale sul costo
    tied_capital              DECIMAL(14,2) NULL,          -- giacenza al costo
    apply_from                DATE          NULL,          -- in pre-saldi: primo giorno dei saldi
    sales_week                INT           NULL,
    reason                    TEXT          NOT NULL,
    PRIMARY KEY (snapshot_date, action, store_id, sku),
    CONSTRAINT fk_proposal_store FOREIGN KEY (store_id) REFERENCES store (id),
    CONSTRAINT fk_proposal_product FOREIGN KEY (product_id) REFERENCES product (id),
    CONSTRAINT fk_proposal_variant FOREIGN KEY (variant_id) REFERENCES product_variant (id),
    CONSTRAINT ck_proposal_action CHECK (action IN ('RIASSORTIMENTO', 'SCONTO'))
);

CREATE TABLE season_balance (
    snapshot_date          DATE          NOT NULL,
    store_id               BIGINT        NOT NULL,
    season                 VARCHAR(2)    NOT NULL,         -- PE o AI
    season_year            VARCHAR(8)    NOT NULL,         -- annata, per esempio AI26
    phase                  VARCHAR(12)   NOT NULL,
    revenue_to_date        DECIMAL(16,2) NOT NULL,
    cost_to_date           DECIMAL(16,2) NOT NULL,
    margin_to_date_pct     DECIMAL(10,2) NULL,
    on_hand                INT           NOT NULL,
    stock_cost             DECIMAL(16,2) NOT NULL,
    expected_revenue       DECIMAL(16,2) NOT NULL,
    season_margin_pct      DECIMAL(10,2) NULL,
    margin_headroom        DECIMAL(16,2) NULL,             -- euro di margine sopra la soglia
    below_threshold        BOOLEAN       NOT NULL,
    reduced_discounts      INT           NOT NULL,
    clearance_loss         DECIMAL(16,2) NOT NULL,
    outlet_basis           VARCHAR(16)   NULL,             -- PROIEZIONE o RESIDUO_REALE
    outlet_pieces          INT           NULL,
    outlet_cost            DECIMAL(16,2) NULL,
    outlet_revenue         DECIMAL(16,2) NULL,
    outlet_profit          DECIMAL(16,2) NULL,
    margin_with_outlet_pct DECIMAL(10,2) NULL,
    PRIMARY KEY (snapshot_date, store_id, season),
    CONSTRAINT fk_balance_store FOREIGN KEY (store_id) REFERENCES store (id)
);

-- Previsioni: una riga per negozio, giorno e misura ('vendite' in euro, 'ingressi' in visitatori)
CREATE VIEW v_fact_forecast AS
SELECT CAST(DATE_FORMAT(f.forecast_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       f.store_id        AS store_key,
       f.measure,
       f.forecast_value,
       f.forecast_source,
       f.reference_value,
       f.model_value,
       f.model_variant,
       f.horizon_days,
       f.origin_date,
       f.weather_source,
       f.actual_value,
       f.deviation
FROM forecast f;

-- Giacenze del lunedì: si sommano tra negozi e articoli, non tra settimane diverse
CREATE VIEW v_fact_stock AS
SELECT CAST(DATE_FORMAT(k.snapshot_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       k.store_id                  AS store_key,
       v.product_id                AS product_key,
       k.variant_id                AS variant_key,
       v.size_label,
       v.color,
       k.on_hand,
       k.on_hand * p.unit_cost     AS stock_cost,
       k.on_hand * p.list_price    AS stock_retail
FROM stock_snapshot k
JOIN product_variant v ON v.id = k.variant_id
JOIN product p ON p.id = v.product_id;

-- Resi: la data è quella del reso
CREATE VIEW v_fact_return AS
SELECT CAST(DATE_FORMAT(r.return_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       r.store_id     AS store_key,
       v.product_id   AS product_key,
       r.variant_id   AS variant_key,
       v.size_label,
       r.channel      AS channel_code,
       r.reason,
       r.sale_date,
       r.quantity,
       r.amount
FROM sales_return r
JOIN product_variant v ON v.id = r.variant_id;

CREATE VIEW v_fact_assortment AS
SELECT CAST(DATE_FORMAT(a.snapshot_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       a.store_id      AS store_key,
       a.product_id    AS product_key,
       a.variant_id    AS variant_key,
       a.action,
       a.sku,
       v.size_label,
       v.color,
       a.priority,
       a.season,
       a.phase,
       a.on_hand,
       a.sold_8_weeks,
       a.coverage_weeks,
       a.order_quantity,
       a.discount_percent,
       a.list_price,
       a.discounted_price,
       a.margin_after_discount_pct,
       a.tied_capital,
       a.apply_from,
       a.sales_week,
       a.stock_date,
       -- il testo del motivo serve solo per le proposte di oggi: sullo storico peserebbe sul modello importato
       CASE WHEN a.snapshot_date = (SELECT MAX(snapshot_date) FROM assortment_proposal) THEN a.reason END AS reason
FROM assortment_proposal a
LEFT JOIN product_variant v ON v.id = a.variant_id;

CREATE VIEW v_fact_season_balance AS
SELECT CAST(DATE_FORMAT(b.snapshot_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       b.store_id AS store_key,
       b.season,
       b.season_year,
       b.phase,
       b.revenue_to_date,
       b.cost_to_date,
       b.on_hand,
       b.stock_cost,
       b.expected_revenue,
       b.season_margin_pct,
       b.margin_headroom,
       b.below_threshold,
       b.reduced_discounts,
       b.clearance_loss,
       b.outlet_basis,
       b.outlet_pieces,
       b.outlet_cost,
       b.outlet_revenue,
       b.outlet_profit,
       b.margin_with_outlet_pct
FROM season_balance b;
