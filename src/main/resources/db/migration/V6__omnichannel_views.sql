-- V6: viste per Power BI sul modello omnicanale (fase 3).
-- Le viste esistenti mantengono le stesse colonne e ne aggiungono di nuove in coda:
-- il report della fase 1 continua a funzionare e le nuove colonne compaiono al primo aggiornamento.

CREATE OR REPLACE VIEW v_dim_store AS
SELECT s.id        AS store_key,
       s.code      AS store_code,
       s.name      AS store_name,
       s.city,
       s.province,
       d.code      AS district_code,
       d.name      AS district_name,
       d.manager   AS district_manager,
       s.sqm,
       s.opened_on,
       s.active,
       s.channel   AS channel_code
FROM store s
JOIN district d ON d.id = s.district_id;

CREATE OR REPLACE VIEW v_dim_product AS
SELECT p.id   AS product_key,
       p.sku,
       p.name AS product_name,
       c.name AS category_name,
       p.list_price,
       p.unit_cost,
       p.brand,
       p.subcategory,
       p.season,
       p.launch_date,
       p.status
FROM product p
JOIN category c ON c.id = p.category_id;

CREATE OR REPLACE VIEW v_fact_sales AS
SELECT sa.id                                              AS sale_id,
       CAST(DATE_FORMAT(sa.sale_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       sa.store_id                                        AS store_key,
       sa.product_id                                      AS product_key,
       sa.quantity,
       sa.unit_price,
       sa.amount,
       sa.cost_amount,
       sa.amount - sa.cost_amount                         AS margin_amount,
       sa.transaction_id                                  AS transaction_key,
       sa.variant_id                                      AS variant_key,
       sa.list_price,
       sa.discount_amount
FROM sale sa;

-- Dimensione canale: due righe fisse
CREATE OR REPLACE VIEW v_dim_channel AS
SELECT 'STORE' AS channel_code, 'Negozio' AS channel_name
UNION ALL
SELECT 'ONLINE', 'Online';

-- Uno scontrino (o ordine) per riga: base di scontrino medio, UPT, mix dei pagamenti, ore
CREATE OR REPLACE VIEW v_fact_transaction AS
SELECT t.id                                                    AS transaction_key,
       CAST(DATE_FORMAT(t.business_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       t.store_id                                              AS store_key,
       t.channel                                               AS channel_code,
       HOUR(t.created_at)                                      AS hour_of_day,
       t.payment_method,
       t.source,
       t.units,
       t.total_amount
FROM sales_transaction t
WHERE t.status = 'COMPLETED';

-- Ingressi in negozio per ora: denominatore della conversione in negozio
CREATE OR REPLACE VIEW v_fact_traffic AS
SELECT tr.store_id                                               AS store_key,
       CAST(DATE_FORMAT(tr.business_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       tr.hour_of_day,
       tr.visitors
FROM store_traffic tr;

-- Funnel online per giorno: storico aggregato più gli eventi reali del negozio online simulato
CREATE OR REPLACE VIEW v_fact_web_funnel AS
SELECT CAST(DATE_FORMAT(f.business_date, '%Y%m%d') AS UNSIGNED) AS date_key,
       SUM(f.sessions)      AS sessions,
       SUM(f.product_views) AS product_views,
       SUM(f.add_to_cart)   AS add_to_cart,
       SUM(f.checkouts)     AS checkouts,
       SUM(f.payments)      AS payments,
       SUM(f.orders)        AS orders
FROM (
    SELECT business_date, sessions, product_views, add_to_cart, checkouts, payments, orders
    FROM web_funnel_daily
    UNION ALL
    SELECT ws.business_date,
           1,
           MAX(e.event_type = 'PRODUCT_CLICK'),
           MAX(e.event_type = 'ADD_TO_CART'),
           MAX(e.event_type = 'CHECKOUT_START'),
           MAX(e.event_type = 'PAYMENT_START'),
           MAX(e.event_type = 'PURCHASE')
    FROM web_session ws
    LEFT JOIN web_event e ON e.session_id = ws.id
    GROUP BY ws.id, ws.business_date
) f
GROUP BY f.business_date;
