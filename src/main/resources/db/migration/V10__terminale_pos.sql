-- Fase 12 (contratto del terminale POS): un terminale per ogni negozio fisico e i dati che il terminale
-- può comunicare al backend. Nessuna colonna per numero di carta, scadenza o PIN: il backend non li riceve mai.
-- Il metodo di pagamento resta CARD: un pagamento col terminale è un pagamento con carta, e KPI, viste
-- di Power BI e assistente non cambiano. Si riconosce dal terminale valorizzato (payment.terminal_id).

CREATE TABLE pos_terminal (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    code       VARCHAR(20) NOT NULL,
    store_id   BIGINT      NOT NULL,
    active     TINYINT(1)  NOT NULL DEFAULT 1,
    created_at DATETIME    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_pos_terminal_code  UNIQUE (code),
    CONSTRAINT uk_pos_terminal_store UNIQUE (store_id),
    CONSTRAINT fk_pos_terminal_store FOREIGN KEY (store_id) REFERENCES store (id)
);

-- Un terminale per negozio fisico (MI01 -> MI01-POS). WEB01 non ne ha: il canale online paga con il simulatore
INSERT INTO pos_terminal (code, store_id, active, created_at)
SELECT CONCAT(s.code, '-POS'), s.id, s.active, TIMESTAMP('2026-12-03 00:00:00')
FROM store s
WHERE s.channel = 'STORE'
ORDER BY s.id;

-- Il carrello in attesa sul terminale ricorda quale terminale e fino a quando vale la richiesta (90 secondi)
ALTER TABLE checkout
    ADD COLUMN terminal_id BIGINT   NULL,
    ADD COLUMN expires_at  DATETIME NULL,
    ADD CONSTRAINT fk_checkout_terminal FOREIGN KEY (terminal_id) REFERENCES pos_terminal (id);

-- Dati dell'esito: modalità di lettura, codice di autorizzazione, PIN verificato (1 sì, 0 no, NULL se non applicabile)
ALTER TABLE payment
    ADD COLUMN terminal_id  BIGINT      NULL,
    ADD COLUMN read_mode    VARCHAR(12) NULL,
    ADD COLUMN auth_code    VARCHAR(6)  NULL,
    ADD COLUMN pin_verified TINYINT(1)  NULL,
    ADD CONSTRAINT fk_payment_terminal FOREIGN KEY (terminal_id) REFERENCES pos_terminal (id),
    ADD CONSTRAINT ck_payment_read_mode CHECK (read_mode IS NULL OR read_mode IN ('CHIP', 'CONTACTLESS', 'STRIPE')),
    ADD CONSTRAINT ck_payment_auth_code CHECK (auth_code IS NULL OR auth_code REGEXP '^[0-9]{6}$'),
    -- Senza terminale questi dati non hanno senso: i pagamenti in contanti e col simulatore restano come prima
    ADD CONSTRAINT ck_payment_pos_data CHECK (terminal_id IS NOT NULL
        OR (read_mode IS NULL AND auth_code IS NULL AND pin_verified IS NULL));
