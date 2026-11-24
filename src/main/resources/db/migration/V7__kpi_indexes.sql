-- V7: indici di copertura per i KPI (fase 5).
-- Con 1,8 milioni di righe di vendita le query dei KPI leggevano l'indice sulla data e poi, riga per riga,
-- la tabella per prendere importi e quantità. Un indice "di copertura" contiene già tutte le colonne che
-- servono alla query: MySQL risponde leggendo solo l'indice (in EXPLAIN compare "Using index").
-- La creazione richiede qualche decina di secondi al primo avvio, una volta sola.

-- Righe di vendita: summary, monthly, stores, categories, top-products
CREATE INDEX ix_sale_kpi ON sale (sale_date, store_id, product_id, quantity, amount, cost_amount);
-- Il nuovo indice comincia con sale_date: quello vecchio sulla sola data diventa un doppione
DROP INDEX ix_sale_date ON sale;

-- Scontrini: /kpi/channel e /kpi/hourly filtrano per data e stato, raggruppano per canale e ora
CREATE INDEX ix_transaction_kpi
    ON sales_transaction (business_date, status, channel, created_at, units, total_amount);
DROP INDEX ix_transaction_date ON sales_transaction;

-- Ingressi: la chiave primaria comincia dal negozio, i KPI filtrano per data su tutti i negozi
CREATE INDEX ix_traffic_date ON store_traffic (business_date, hour_of_day, visitors);
