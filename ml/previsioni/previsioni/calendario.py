"""Festività italiane nazionali e variabili di calendario. Nessuna dipendenza dal database."""
from datetime import date, timedelta

import numpy as np
import pandas as pd

# (mese, giorno) delle festività a data fissa
FISSE = {(1, 1), (1, 6), (4, 25), (5, 1), (6, 2), (8, 15), (11, 1), (12, 8), (12, 25), (12, 26)}


def pasqua(anno: int) -> date:
    """Domenica di Pasqua (algoritmo di Gauss per il calendario gregoriano)."""
    a, b, c = anno % 19, anno // 100, anno % 100
    d, e = b // 4, b % 4
    f = (b + 8) // 25
    g = (b - f + 1) // 3
    h = (19 * a + b - d - g + 15) % 30
    i, k = c // 4, c % 4
    l = (32 + 2 * e + 2 * i - h - k) % 7
    m = (a + 11 * h + 22 * l) // 451
    mese = (h + l - 7 * m + 114) // 31
    giorno = (h + l - 7 * m + 114) % 31 + 1
    return date(anno, mese, giorno)


def e_festivo(giorno: date) -> bool:
    return (giorno.month, giorno.day) in FISSE or giorno == pasqua(giorno.year) + timedelta(days=1)


def variabili_calendario(date_target: pd.Series) -> pd.DataFrame:
    """Variabili di calendario del giorno previsto: giorno della settimana (7 colonne), mese come seno e coseno,
    festivo, vigilia di festivo."""
    d = pd.to_datetime(date_target).reset_index(drop=True)
    fest = d.dt.date.map(e_festivo).astype(float)
    vigilia = (d + pd.Timedelta(days=1)).dt.date.map(e_festivo).astype(float)
    out = {f"wd{k}": (d.dt.day_of_week == k).astype(float) for k in range(7)}
    angolo = 2 * np.pi * (d.dt.month - 1) / 12
    out["mese_sin"] = np.sin(angolo)
    out["mese_cos"] = np.cos(angolo)
    out["festivo"] = fest
    out["vigilia"] = vigilia
    return pd.DataFrame(out)


COLONNE_CALENDARIO = [f"wd{k}" for k in range(7)] + ["mese_sin", "mese_cos", "festivo", "vigilia"]
