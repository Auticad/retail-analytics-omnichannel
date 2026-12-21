-- LEFT JOIN dal negozio: chi non ha vendite deve comparire con zero.
CREATE VIEW v_store_revenue AS
SELECT s.code AS store_code,
       COALESCE(SUM(l.quantity * l.unit_price), 0) AS revenue
FROM store s
LEFT JOIN sales_transaction t ON t.store_id = s.id
LEFT JOIN transaction_line l ON l.transaction_id = t.id
GROUP BY s.id, s.code;

-- Il join con le righe moltiplica gli scontrini: per contarli serve COUNT(DISTINCT).
CREATE VIEW v_store_kpi AS
SELECT s.code AS store_code,
       COUNT(DISTINCT t.id)                        AS transactions,
       COALESCE(SUM(l.quantity), 0)                AS units,
       COALESCE(SUM(l.quantity * l.unit_price), 0) AS revenue,
       ROUND(SUM(l.quantity) / NULLIF(COUNT(DISTINCT t.id), 0), 2)                AS upt,
       ROUND(SUM(l.quantity * l.unit_price) / NULLIF(COUNT(DISTINCT t.id), 0), 2) AS avg_ticket
FROM store s
LEFT JOIN sales_transaction t ON t.store_id = s.id
LEFT JOIN transaction_line l ON l.transaction_id = t.id
GROUP BY s.id, s.code;

CREATE VIEW v_unsold_products AS
SELECT p.sku
FROM product p
WHERE NOT EXISTS (SELECT 1 FROM transaction_line l WHERE l.product_id = p.id);

CREATE VIEW v_top_product_per_store AS
WITH venduto AS (
    SELECT t.store_id, l.product_id, SUM(l.quantity) AS units
    FROM sales_transaction t
    JOIN transaction_line l ON l.transaction_id = t.id
    GROUP BY t.store_id, l.product_id
), classifica AS (
    SELECT s.code AS store_code, p.sku, v.units,
           ROW_NUMBER() OVER (PARTITION BY v.store_id ORDER BY v.units DESC, p.sku) AS posizione
    FROM venduto v
    JOIN store s ON s.id = v.store_id
    JOIN product p ON p.id = v.product_id
)
SELECT store_code, sku, units
FROM classifica
WHERE posizione = 1;
