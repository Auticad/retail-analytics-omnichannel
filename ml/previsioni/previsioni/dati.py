"""Lettura dei dati dal database (solo viste v_dim_store, v_fact_sales, v_fact_traffic, v_dim_date e la tabella weather_daily)."""
from __future__ import annotations

import pandas as pd
from sqlalchemy import text


def negozi(motore, canale: str) -> pd.DataFrame:
    """Negozi attivi del canale: store_key, store_code, province."""
    return pd.read_sql(text("""
        SELECT store_key, store_code, province FROM v_dim_store
        WHERE channel_code = :canale AND active = 1 ORDER BY store_key"""), motore, params={"canale": canale})


def serie_giornaliera(motore, misura: str, canale: str) -> pd.DataFrame:
    """Totale giornaliero per negozio: colonne data, store_key, valore.
    misura 'vendite' = somma di amount; 'ingressi' = somma dei visitatori su tutte le ore."""
    if misura == "vendite":
        sql = """SELECT d.date_value AS data, f.store_key, SUM(f.amount) AS valore
                 FROM v_fact_sales f JOIN v_dim_date d ON d.date_key = f.date_key
                 JOIN v_dim_store s ON s.store_key = f.store_key
                 WHERE s.channel_code = :canale AND s.active = 1
                 GROUP BY d.date_value, f.store_key"""
    elif misura == "ingressi":
        sql = """SELECT d.date_value AS data, f.store_key, SUM(f.visitors) AS valore
                 FROM v_fact_traffic f JOIN v_dim_date d ON d.date_key = f.date_key
                 JOIN v_dim_store s ON s.store_key = f.store_key
                 WHERE s.channel_code = :canale AND s.active = 1
                 GROUP BY d.date_value, f.store_key"""
    else:
        raise ValueError(f"Misura sconosciuta: {misura}")
    t = pd.read_sql(text(sql), motore, params={"canale": canale})
    t["data"] = pd.to_datetime(t["data"])
    t["valore"] = t["valore"].astype(float)
    return t


def ingressi_con_provincia(motore, canale: str) -> pd.DataFrame:
    """Ingressi giornalieri con provincia del negozio: colonne data, store_key, province, visitors."""
    t = serie_giornaliera(motore, "ingressi", canale).rename(columns={"valore": "visitors"})
    return t.merge(negozi(motore, canale)[["store_key", "province"]], on="store_key")


def ingressi_orari(motore, canale: str) -> pd.DataFrame:
    """Ingressi per negozio, giorno e ora: colonne data, store_key, hour_of_day, visitors."""
    t = pd.read_sql(text("""
        SELECT d.date_value AS data, f.store_key, f.hour_of_day, f.visitors
        FROM v_fact_traffic f JOIN v_dim_date d ON d.date_key = f.date_key
        JOIN v_dim_store s ON s.store_key = f.store_key
        WHERE s.channel_code = :canale AND s.active = 1"""), motore, params={"canale": canale})
    t["data"] = pd.to_datetime(t["data"])
    return t


def meteo(motore) -> pd.DataFrame:
    """Tutto weather_daily: province, data, temp_min, temp_max, rain_mm, category, source."""
    t = pd.read_sql(text("""SELECT province, weather_date AS data, temp_min, temp_max, rain_mm, category, source
                            FROM weather_daily"""), motore)
    t["data"] = pd.to_datetime(t["data"])
    for c in ("temp_min", "temp_max", "rain_mm"):
        t[c] = t[c].astype(float)
    return t
