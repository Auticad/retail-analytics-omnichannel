-- V11 (fase 13): meteo giornaliero per provincia, usato dalle previsioni (TensorFlow).
-- Una riga per provincia e giorno. La colonna source dice da dove viene il dato, perché ogni analisi che usa il meteo
-- deve dichiarare la fonte:
--   SINTETICO  = storico generato dal progetto (script ml/previsioni, comando "meteo genera"): tarato sulle medie
--                mensili reali della provincia (archivio Open-Meteo) e legato agli ingressi già generati; NON è il
--                tempo che ha fatto davvero in quei giorni
--   OPEN-METEO = osservato o previsto, scaricato da Open-Meteo (giorni nuovi, fasi successive)
-- Le vendite, i KPI e i report di Power BI storici non cambiano: il meteo è una tabella in più, nessuna vista la usa.

CREATE TABLE weather_daily (
    province     VARCHAR(2)   NOT NULL,
    weather_date DATE         NOT NULL,
    temp_min     DECIMAL(4,1) NOT NULL,
    temp_max     DECIMAL(4,1) NOT NULL,
    rain_mm      DECIMAL(5,1) NOT NULL,
    category     VARCHAR(10)  NOT NULL,
    source       VARCHAR(10)  NOT NULL,
    PRIMARY KEY (province, weather_date),
    CONSTRAINT ck_weather_category CHECK (category IN ('sereno', 'nuvoloso', 'pioggia', 'neve')),
    CONSTRAINT ck_weather_source   CHECK (source IN ('SINTETICO', 'OPEN-METEO')),
    CONSTRAINT ck_weather_temp     CHECK (temp_min <= temp_max),
    CONSTRAINT ck_weather_rain     CHECK (rain_mm >= 0)
);

-- Le analisi leggono per data su tutte le province: l'indice con la data davanti serve a quello
CREATE INDEX ix_weather_date ON weather_daily (weather_date, province);
