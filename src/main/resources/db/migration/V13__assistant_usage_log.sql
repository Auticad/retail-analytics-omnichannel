-- V13 (fase 15): registro d'uso della chat di prova con fonti esterne.
-- Risponde a "chi e che cosa controlla" SENZA conservare il testo di domande e risposte né contenuti esterni:
--   user_role      ruolo di chi chiede (MANAGER...), sempre presente
--   user_name      nome utente, solo se la persona ha dato il consenso (casella nella pagina Assistente), altrimenti NULL
--   mode           modalita' della domanda (oggi solo WEB)
--   sources        fonti consultate: solo il dominio, separati da virgola (vuoto se nessuna)
--   tools          strumenti chiamati, separati da virgola
--   external_calls richieste HTTP reali ai siti esterni per quella domanda
--   outcome        OK, BLOCCATO_FLAG (tentativo a flag spento: nessuna richiesta al modello ne' ai siti), ERRORE
--   flag_active    stato del flag retail.assistant.fonti-esterne.attive al momento della domanda
-- Nessuna vista, KPI o report la usa: e' una tabella di sola registrazione.

CREATE TABLE assistant_usage_log (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    logged_at      DATETIME     NOT NULL,
    user_role      VARCHAR(20)  NOT NULL,
    user_name      VARCHAR(30)  NULL,
    mode           VARCHAR(10)  NOT NULL,
    sources        VARCHAR(200) NOT NULL DEFAULT '',
    tools          VARCHAR(120) NOT NULL DEFAULT '',
    external_calls SMALLINT     NOT NULL DEFAULT 0,
    outcome        VARCHAR(20)  NOT NULL,
    flag_active    BOOLEAN      NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_usage_log_outcome CHECK (outcome IN ('OK', 'BLOCCATO_FLAG', 'ERRORE')),
    CONSTRAINT ck_usage_log_calls   CHECK (external_calls >= 0)
);

CREATE INDEX ix_usage_log_when ON assistant_usage_log (logged_at);
