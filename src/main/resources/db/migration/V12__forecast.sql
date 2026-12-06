-- V12 (fase 13, giorno 2): previsioni giornaliere per negozio e registro dei calcoli.
-- Nessuna vista di Power BI usa queste tabelle: i report esistenti non cambiano.

CREATE TABLE forecast_run (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    -- OPERATIVA: fatta prima di conoscere il consuntivo; RICOSTRUITA: ripetuta dopo, per un giorno passato
    run_type       VARCHAR(12)  NOT NULL,
    origin_date    DATE         NOT NULL,           -- ultimo giorno completo usato dal calcolo
    started_at     DATETIME     NOT NULL,           -- ora di Roma
    requested_by   VARCHAR(60)  NULL,
    forecast_rows  INT          NOT NULL,
    model_rows     INT          NOT NULL,           -- righe in cui il previsto viene dal modello
    skipped_rows   INT          NOT NULL,           -- negozio e giorno senza storia sufficiente
    weather_status VARCHAR(16)  NOT NULL,
    weather_until  DATE         NULL,               -- ultimo giorno previsto per cui c'era il meteo
    serving_status VARCHAR(16)  NOT NULL,
    note           VARCHAR(500) NULL,
    PRIMARY KEY (id),
    CONSTRAINT ck_forecast_run_type CHECK (run_type IN ('OPERATIVA', 'RICOSTRUITA')),
    CONSTRAINT ck_forecast_run_weather CHECK (weather_status IN ('OPEN-METEO', 'NON_DISPONIBILE', 'ARCHIVIO', 'DISATTIVATO')),
    CONSTRAINT ck_forecast_run_serving CHECK (serving_status IN ('OK', 'NON_DISPONIBILE', 'NON_USATO'))
);

CREATE TABLE forecast (
    store_id        BIGINT        NOT NULL,
    forecast_date   DATE          NOT NULL,
    measure         VARCHAR(8)    NOT NULL,
    forecast_value  DECIMAL(14,2) NOT NULL,         -- previsto (euro oppure visitatori)
    forecast_source VARCHAR(11)   NOT NULL,         -- da dove viene il previsto: modello oppure riferimento
    reference_value DECIMAL(16,4) NOT NULL,         -- riferimento stagionale, sempre calcolato
    model_value     DECIMAL(16,4) NULL,             -- risposta di TensorFlow Serving, anche quando non è la scelta
    model_variant   VARCHAR(11)   NULL,             -- variante del modello che ha prodotto model_value
    horizon_days    TINYINT       NOT NULL,
    origin_date     DATE          NOT NULL,
    weather_source  VARCHAR(10)   NULL,             -- valorizzata quando model_value usa il meteo
    actual_value    DECIMAL(14,2) NULL,             -- consuntivo, solo per i giorni completi
    deviation       DECIMAL(14,2) NULL,             -- consuntivo - previsto
    deviation_pct   DECIMAL(12,1) NULL,             -- deviation in percentuale del previsto
    run_id          BIGINT        NOT NULL,
    PRIMARY KEY (store_id, forecast_date, measure),
    CONSTRAINT fk_forecast_store FOREIGN KEY (store_id) REFERENCES store (id) ON DELETE CASCADE,
    CONSTRAINT fk_forecast_run FOREIGN KEY (run_id) REFERENCES forecast_run (id),
    CONSTRAINT ck_forecast_measure CHECK (measure IN ('vendite', 'ingressi')),
    CONSTRAINT ck_forecast_source CHECK (forecast_source IN ('modello', 'riferimento'))
);

CREATE INDEX ix_forecast_date ON forecast (forecast_date, measure);
