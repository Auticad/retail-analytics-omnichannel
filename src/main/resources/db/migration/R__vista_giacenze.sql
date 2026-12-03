-- Fase 12-bis: giacenza del lunedì per negozio e variante con i dati dell'articolo, in una vista.
-- Migrazione ripetibile (R__): non usa un numero di versione, quindi la V11 resta libera per il meteo della
-- fase 13. Flyway la riapplica da sola se il file cambia. La legge il motore di assortimento
-- (ProposteAssortimentoRepository); le vendite si aggiungono nella query, perché dipendono dalla data.
CREATE OR REPLACE VIEW v_giacenza_variante AS
SELECT k.snapshot_date,
       k.store_id,
       st.code        AS store_code,
       st.channel     AS channel,
       v.product_id   AS product_id,
       k.variant_id   AS variant_id,
       v.sku          AS variant_sku,
       p.sku          AS article_sku,
       p.name         AS article,
       c.id           AS category_id,
       c.name         AS category,
       p.season       AS season,
       v.size_label   AS size_label,
       v.color        AS color,
       p.list_price   AS list_price,
       p.unit_cost    AS unit_cost,
       k.on_hand      AS on_hand
FROM stock_snapshot k
JOIN store st ON st.id = k.store_id
JOIN product_variant v ON v.id = k.variant_id
JOIN product p ON p.id = v.product_id
JOIN category c ON c.id = p.category_id;
