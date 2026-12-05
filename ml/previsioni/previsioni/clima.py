"""Clima di riferimento per provincia: scarico dall'archivio Open-Meteo e medie mensili.

L'archivio (https://archive-api.open-meteo.com/v1/archive) non richiede chiave per l'uso non commerciale.
Dati: Open-Meteo.com (CC BY 4.0), che si basano su reanalisi ERA5 / ECMWF; vedi README del progetto per l'attribuzione.
I valori del clima NON sono scritti nel codice: si scaricano e si tengono in una cache CSV per provincia
(ml/previsioni/dati/clima/<PROVINCIA>.csv).
"""
from __future__ import annotations

import time
from datetime import date
from pathlib import Path

import numpy as np
import pandas as pd
import requests

from previsioni import config

URL = "https://archive-api.open-meteo.com/v1/archive"
VARIABILI = "temperature_2m_max,temperature_2m_min,precipitation_sum,weather_code"
PERIODO = (date(2015, 1, 1), date(2024, 12, 31))   # dieci anni interi: bastano per medie mensili stabili
CATEGORIE = ("sereno", "nuvoloso", "pioggia", "neve")
MIN_GIORNI_CLASSE = 5                              # sotto questa numerosità una classe non ha medie proprie
COLONNE = ["data", "tmax", "tmin", "precipitazione", "codice"]


def categoria_da_codice(codice) -> str:
    """Codice meteo WMO (il più severo del giorno) -> categoria del progetto."""
    if codice is None or (isinstance(codice, float) and np.isnan(codice)):
        return "nuvoloso"
    c = int(codice)
    if c in (71, 73, 75, 77, 85, 86):
        return "neve"
    if 51 <= c <= 67 or 80 <= c <= 82 or 95 <= c <= 99:
        return "pioggia"
    if c in (0, 1):
        return "sereno"
    return "nuvoloso"          # 2, 3 (variabile, coperto) e 45, 48 (nebbia)


def analizza_risposta(risposta: dict) -> pd.DataFrame:
    """Risposta JSON dell'archivio -> tabella giornaliera. Fallisce con un messaggio chiaro se il formato è diverso."""
    try:
        d = risposta["daily"]
        tabella = pd.DataFrame({
            "data": pd.to_datetime(d["time"]),
            "tmax": d["temperature_2m_max"],
            "tmin": d["temperature_2m_min"],
            "precipitazione": d["precipitation_sum"],
            "codice": d["weather_code"],
        })
    except (KeyError, TypeError, ValueError) as errore:
        raise ValueError(f"Risposta Open-Meteo in un formato inatteso: {errore!r}") from errore
    if tabella.empty or tabella[["tmax", "tmin"]].isna().all().any():
        raise ValueError("Risposta Open-Meteo senza temperature")
    return tabella


def percorso_cache(provincia: str, cartella: Path | None = None) -> Path:
    return (cartella or config.DATI / "clima") / f"{provincia}.csv"


def scarica(provincia: str, cartella: Path | None = None, forza: bool = False, sessione=None) -> Path:
    """Scarica il clima di una provincia nella cache CSV (se non c'è già). Con 429 riprova aspettando."""
    destinazione = percorso_cache(provincia, cartella)
    if destinazione.exists() and not forza:
        return destinazione
    lat, lon = config.PROVINCE[provincia]
    parametri = {"latitude": lat, "longitude": lon, "start_date": PERIODO[0].isoformat(),
                 "end_date": PERIODO[1].isoformat(), "daily": VARIABILI, "timezone": "Europe/Rome"}
    http = sessione or requests
    for tentativo in range(4):
        risposta = http.get(URL, params=parametri, timeout=60)
        if risposta.status_code == 429:
            time.sleep(15 * (tentativo + 1))
            continue
        risposta.raise_for_status()
        break
    else:
        raise RuntimeError("Open-Meteo risponde 429 (troppe richieste): riprova tra qualche minuto")
    tabella = analizza_risposta(risposta.json())
    destinazione.parent.mkdir(parents=True, exist_ok=True)
    tabella.to_csv(destinazione, index=False, date_format="%Y-%m-%d")
    return destinazione


def leggi_cache(provincia: str, cartella: Path | None = None) -> pd.DataFrame:
    percorso = percorso_cache(provincia, cartella)
    if not percorso.exists():
        raise SystemExit(f"Clima di {provincia} non scaricato ({percorso}): esegui prima  python -m previsioni meteo scarica")
    tabella = pd.read_csv(percorso, parse_dates=["data"])
    if list(tabella.columns) != COLONNE:
        raise ValueError(f"{percorso}: colonne inattese {list(tabella.columns)}")
    return tabella


def statistiche_mensili(clima: pd.DataFrame) -> dict:
    """Medie mensili del clima reale di una provincia, da cui si tara il meteo sintetico.

    Per ogni mese: frequenza dei giorni con precipitazione (categoria pioggia o neve), quota di neve tra questi,
    millimetri medi nei giorni di precipitazione, quota di giorni sereni tra gli asciutti, temperature medie
    (complessive e per classe: asciutto, pioggia, neve), deviazioni standard e correlazione tra le anomalie di
    massima e minima. Per la persistenza (autocorrelazione a un giorno) un solo valore per provincia.
    """
    t = clima.copy()
    t["categoria"] = t["codice"].map(categoria_da_codice)
    t["mese"] = t["data"].dt.month
    t["prec"] = t["categoria"].isin(["pioggia", "neve"])
    mensili: dict[int, dict] = {}
    anomalie_max = (t["tmax"] - t.groupby("mese")["tmax"].transform("mean"))
    anomalie_min = (t["tmin"] - t.groupby("mese")["tmin"].transform("mean"))
    for mese, g in t.groupby("mese"):
        prec, secchi = g[g["prec"]], g[~g["prec"]]
        neve = g[g["categoria"] == "neve"]
        usa_neve = len(neve) >= MIN_GIORNI_CLASSE
        classi = {"asciutto": secchi, "pioggia": prec[prec["categoria"] == "pioggia"] if usa_neve else prec, "neve": neve}

        def media(colonna, classe):
            c = classi[classe]
            return float(c[colonna].mean()) if len(c) >= MIN_GIORNI_CLASSE else float(g[colonna].mean())

        mm = prec["precipitazione"].dropna()
        mensili[int(mese)] = {
            "p_prec": float(g["prec"].mean()),
            "f_neve": float(len(neve) / len(prec)) if usa_neve and len(prec) else 0.0,
            "mm_medio": float(mm.mean()) if len(mm) >= MIN_GIORNI_CLASSE else 1.0,
            "p_sereno_asciutti": float((secchi["categoria"] == "sereno").mean()) if len(secchi) else 0.0,
            "tmax_media": float(g["tmax"].mean()), "tmin_media": float(g["tmin"].mean()),
            "tmax_classe": {k: media("tmax", k) for k in classi},
            "tmin_classe": {k: media("tmin", k) for k in classi},
            "sd_tmax": float(anomalie_max[g.index].std()), "sd_tmin": float(anomalie_min[g.index].std()),
            "rho": float(np.corrcoef(anomalie_max[g.index], anomalie_min[g.index])[0, 1]),
        }
    ordinato = t.sort_values("data")
    a = (ordinato["tmax"] - ordinato.groupby("mese")["tmax"].transform("mean")).to_numpy()
    persistenza = float(np.corrcoef(a[:-1], a[1:])[0, 1])
    return {"mesi": mensili, "persistenza": min(max(persistenza, 0.0), 0.95)}
