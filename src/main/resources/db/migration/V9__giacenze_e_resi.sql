-- Fase 11-bis: giacenze settimanali e resi, per l'assistente in modalità Esteso.
-- Le righe non arrivano dai file dei negozi: le calcola l'applicazione (DatiAssortimento) a partire dalle
-- vendite registrate, all'avvio e ogni mattina. Nessuna vista di Power BI e nessun KPI esistente le legge.

-- Giacenza del lunedì mattina per negozio e variante (taglia e colore), dopo le vendite fino a domenica
CREATE TABLE stock_snapshot (
    snapshot_date DATE   NOT NULL,
    store_id      BIGINT NOT NULL,
    variant_id    BIGINT NOT NULL,
    on_hand       INT    NOT NULL,
    PRIMARY KEY (snapshot_date, store_id, variant_id),
    CONSTRAINT fk_stock_store FOREIGN KEY (store_id) REFERENCES store (id),
    CONSTRAINT fk_stock_variant FOREIGN KEY (variant_id) REFERENCES product_variant (id),
    INDEX ix_stock_store_date (store_id, snapshot_date)
);

-- Reso di una riga di vendita, un pezzo per riga. sale_id non ha vincolo verso sale: il generatore dei
-- dati di esempio svuota e ricrea le vendite, e i resi vengono ricalcolati subito dopo.
CREATE TABLE sales_return (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    sale_id     BIGINT        NOT NULL,
    sale_date   DATE          NOT NULL,
    return_date DATE          NOT NULL,
    store_id    BIGINT        NOT NULL,
    channel     VARCHAR(10)   NOT NULL,
    variant_id  BIGINT        NOT NULL,
    quantity    INT           NOT NULL,
    amount      DECIMAL(12,2) NOT NULL,
    reason      VARCHAR(20)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_return_sale UNIQUE (sale_id),
    CONSTRAINT fk_return_store FOREIGN KEY (store_id) REFERENCES store (id),
    CONSTRAINT fk_return_variant FOREIGN KEY (variant_id) REFERENCES product_variant (id),
    CONSTRAINT ck_return_reason CHECK (reason IN ('TAGLIA', 'DIFETTO', 'RIPENSAMENTO')),
    INDEX ix_return_date (return_date),
    INDEX ix_return_sale_date (sale_date)
);
