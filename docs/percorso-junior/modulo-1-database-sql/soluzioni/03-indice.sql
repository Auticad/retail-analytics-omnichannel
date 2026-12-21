-- Prima la colonna cercata con l'uguaglianza (negozio), poi quella cercata per intervallo (data).
CREATE INDEX ix_transaction_store_sold ON sales_transaction (store_id, sold_at);
