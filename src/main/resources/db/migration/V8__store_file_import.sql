-- V8: import dei file CSV dei negozi (fase 8).

-- Numero di riga dello scontrino, solo per le righe arrivate da un file CSV. Serve alla chiave
-- anti-duplicato negozio + scontrino + riga: lo scontrino individua negozio e giorno, la riga il resto.
-- Aggiungere una colonna in fondo è un'operazione istantanea in MySQL 8 e 9; l'indice univoco
-- richiede invece qualche secondo sui circa 1,6 milioni di righe esistenti, una volta sola.
ALTER TABLE sale ADD COLUMN line_no SMALLINT NULL;
-- Le righe senza numero (storico generato, cassa, negozio online) hanno line_no NULL: un indice
-- univoco accetta più NULL, quindi il vincolo vale solo per le righe importate.
CREATE UNIQUE INDEX uk_sale_transaction_line ON sale (transaction_id, line_no);

-- Registro degli import: una riga per file elaborato. La tabella esiste dalla fase 3 (V5); qui si
-- aggiungono tipo di file, esito e contatori del report.
ALTER TABLE import_batch
    ADD COLUMN file_type           VARCHAR(10)  NOT NULL DEFAULT 'VENDITE',
    ADD COLUMN status              VARCHAR(12)  NOT NULL DEFAULT 'COMPLETED',
    ADD COLUMN rows_read           INT          NOT NULL DEFAULT 0,
    ADD COLUMN rows_duplicate      INT          NOT NULL DEFAULT 0,
    ADD COLUMN rows_updated        INT          NOT NULL DEFAULT 0,
    ADD COLUMN transactions_loaded INT          NOT NULL DEFAULT 0,
    ADD COLUMN duration_ms         INT          NOT NULL DEFAULT 0,
    ADD COLUMN imported_by         VARCHAR(40)  NULL,
    ADD COLUMN message             VARCHAR(300) NULL,
    ADD CONSTRAINT fk_import_store FOREIGN KEY (store_id) REFERENCES store (id),
    ADD INDEX ix_import_imported_at (imported_at);

-- Righe scartate, con il motivo: è il "report degli scarti" consultabile dopo l'import
CREATE TABLE import_rejection (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    batch_id    BIGINT       NOT NULL,
    line_number INT          NOT NULL,
    reason      VARCHAR(200) NOT NULL,
    content     VARCHAR(500) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_rejection_batch FOREIGN KEY (batch_id) REFERENCES import_batch (id),
    INDEX ix_rejection_batch (batch_id, line_number)
);
