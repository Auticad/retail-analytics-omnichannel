"""Metriche di errore. Il MAPE esclude i giorni con valore reale zero (negozio chiuso): si riportano sempre
quanti sono; il WAPE (somma degli errori assoluti / somma dei valori reali) non ha il problema e fa da controllo."""
from __future__ import annotations

import numpy as np


def mape(y, previsione) -> tuple[float, int]:
    y, p = np.asarray(y, dtype=float), np.asarray(previsione, dtype=float)
    valido = y > 0
    if not valido.any():
        return float("nan"), int((~valido).sum())
    return float(np.mean(np.abs(y[valido] - p[valido]) / y[valido])), int((~valido).sum())


def wape(y, previsione) -> float:
    y, p = np.asarray(y, dtype=float), np.asarray(previsione, dtype=float)
    totale = y.sum()
    return float(np.abs(y - p).sum() / totale) if totale > 0 else float("nan")

def scegli(mape_modello: float, mape_riferimento: float, wape_modello: float, wape_riferimento: float) -> str:
    """Il modello si usa solo se batte il riferimento sia sul MAPE (pesa allo stesso modo ogni giorno) sia sul WAPE
    (pesa gli euro o i visitatori). Introdotta l'8/12/2026: sulle vendite a 7 giorni con meteo il solo MAPE
    favoriva il modello di 0,66 punti mentre il WAPE no, e un confronto su 8 settimane in sviluppo ha dato ragione al WAPE."""
    return "modello" if mape_modello < mape_riferimento and wape_modello < wape_riferimento else "riferimento"
