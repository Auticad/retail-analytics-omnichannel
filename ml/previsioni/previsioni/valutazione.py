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
