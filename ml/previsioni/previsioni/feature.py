"""Costruzione delle righe di addestramento e di prova per un orizzonte di h giorni.

Una riga = un negozio e un giorno da prevedere (giorno target). Tutto ciò che la riga usa è noto h giorni prima del
target (origine = target - h): valori degli stessi giorni della settimana a distanza di almeno h giorni, media
degli ultimi 28 giorni all'origine, valore di 364 giorni prima. Le variabili di calendario del target sono note
in anticipo. Il meteo del giorno target (variante "con meteo") entra come previsione/osservazione di quel giorno.
"""
from __future__ import annotations

import math
from datetime import date

import numpy as np
import pandas as pd

from previsioni import config
from previsioni.calendario import COLONNE_CALENDARIO, pasqua, variabili_calendario

COLONNE_STORICO = ["l1", "l2", "l3", "l4", "y364", "ha364", "crescita"]
COLONNE_METEO = ["tmax", "tmin", "pioggia_log", "cat_nuvoloso", "cat_pioggia", "cat_neve"]


def serie_larga(lungo: pd.DataFrame) -> pd.DataFrame:
    """Tabella data x negozio. NaN prima del primo giorno con dati del negozio, 0 per i giorni senza righe dopo."""
    w = lungo.pivot_table(index="data", columns="store_key", values="valore", aggfunc="sum")
    w = w.reindex(pd.date_range(w.index.min(), w.index.max(), freq="D"))
    for negozio in w.columns:
        primo = w[negozio].first_valid_index()
        w.loc[primo:, negozio] = w.loc[primo:, negozio].fillna(0.0)
    return w


def colonne_x(con_meteo: bool) -> list[str]:
    return COLONNE_STORICO + COLONNE_CALENDARIO + (COLONNE_METEO if con_meteo else [])


def festa_anno_prima(giorno: date) -> date | None:
    """Per Natale, Capodanno e Pasqua (giorni di possibile chiusura): la stessa festa dell'anno prima."""
    if (giorno.month, giorno.day) in ((12, 25), (1, 1)):
        return giorno.replace(year=giorno.year - 1)
    if giorno == pasqua(giorno.year):
        return pasqua(giorno.year - 1)
    return None


def chiusure(S: pd.DataFrame, righe: pd.DataFrame) -> pd.Series:
    """Vero per le righe di un giorno di festa in cui, l'anno prima, quel negozio era a zero: si considera chiuso."""
    chiuso = pd.Series(False, index=righe.index)
    for target in righe["data_target"].unique():
        prima = festa_anno_prima(pd.Timestamp(target).date())
        if prima is not None and pd.Timestamp(prima) in S.index:
            a_zero = S.columns[S.loc[pd.Timestamp(prima)] == 0]
            chiuso |= (righe["data_target"] == target) & righe["store_key"].isin(a_zero)
    return chiuso


def costruisci(S: pd.DataFrame, h: int, negozi: pd.DataFrame, meteo: pd.DataFrame | None = None) -> pd.DataFrame:
    """Righe per tutti i giorni target possibili.

    S: serie_larga. negozi: store_key, province. meteo: tabella di weather_daily (province, data, ...), oppure None
    per la variante senza meteo. Colonne restituite: store_key, data_target, y, scala, tutte le colonne x e
    'riferimento' (previsione del riferimento stagionale).
    """
    passi = math.ceil(h / 7)
    primo_lag = 7 * passi                                  # almeno h giorni prima del target, stesso giorno della settimana
    mobile = S.rolling(config.FINESTRA_MEDIA, min_periods=config.FINESTRA_MEDIA).mean()
    scala = mobile.shift(h)                                # media degli ultimi 28 giorni all'origine
    scala_anno_prima = mobile.shift(h + 364)
    larghe = {"y": S, "scala": scala, "scala_prec": scala_anno_prima, "y364": S.shift(364)}
    for k in (1, 2, 3, 4):
        larghe[f"l{k}"] = S.shift(primo_lag + 7 * (k - 1))
    n_d, n_s = S.shape
    base = pd.DataFrame({"data_target": np.repeat(S.index.values, n_s), "store_key": np.tile(S.columns.values, n_d)})
    for nome, w in larghe.items():
        base[nome] = w.to_numpy().ravel()
    base = base[base[["y", "scala", "l1", "l2", "l3", "l4"]].notna().all(axis=1) & (base["scala"] > 0)].reset_index(drop=True)

    base["ha364"] = base["y364"].notna().astype(float)
    crescita = (base["scala"] / base["scala_prec"]).where(base["scala_prec"] > 0)
    # riferimento stagionale: stesso giorno dell'anno prima per la crescita recente; senza anno prima, la settimana prima
    crescita_ok = crescita.clip(0.5, 2.0)
    # un anno prima a zero (negozio chiuso: 364 giorni prima del 24/12 c'è il 25/12) non è un termine di confronto:
    # si ripiega sul primo valore maggiore di zero fra le settimane precedenti
    ripiego = base[["l1", "l2", "l3", "l4"]].where(lambda t: t > 0).bfill(axis=1).iloc[:, 0].fillna(base["l1"])
    anno_prima_valido = base["ha364"].eq(1.0) & crescita_ok.notna() & (base["y364"] > 0)
    base["riferimento"] = np.where(anno_prima_valido, base["y364"] * crescita_ok, ripiego)
    base.loc[chiusure(S, base), "riferimento"] = 0.0
    base["crescita"] = crescita_ok.fillna(1.0)
    base["y364"] = base["y364"].fillna(base["l1"])
    for c in ("l1", "l2", "l3", "l4", "y364"):
        base[c] = base[c] / base["scala"]

    cal = variabili_calendario(base["data_target"])
    base = pd.concat([base, cal], axis=1)

    if meteo is not None:
        prov = negozi.set_index("store_key")["province"]
        base["province"] = base["store_key"].map(prov)
        m = meteo.rename(columns={"data": "data_target"})[["province", "data_target", "temp_min", "temp_max", "rain_mm", "category"]]
        base = base.merge(m, on=["province", "data_target"], how="inner")
        base["tmax"], base["tmin"] = base["temp_max"], base["temp_min"]
        base["pioggia_log"] = np.log1p(base["rain_mm"])
        for categoria in ("nuvoloso", "pioggia", "neve"):
            base[f"cat_{categoria}"] = (base["category"] == categoria).astype(float)
    return base.sort_values(["data_target", "store_key"]).reset_index(drop=True)


def separa(righe: pd.DataFrame, ultimo_giorno: pd.Timestamp, giorni_prova: int = config.GIORNI_PROVA):
    """Addestramento (target prima delle ultime `giorni_prova` giornate) e prova (le ultime giornate)."""
    inizio_prova = ultimo_giorno - pd.Timedelta(days=giorni_prova - 1)
    return righe[righe["data_target"] < inizio_prova], righe[righe["data_target"] >= inizio_prova]
