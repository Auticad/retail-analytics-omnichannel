"""Dati di prova costruiti qui (fixture): servono SOLO ai test. I numeri non rappresentano il clima di nessun luogo."""
import numpy as np
import pandas as pd
import pytest


def clima_finto(anni=("2015-01-01", "2024-12-31"), seme=1) -> pd.DataFrame:
    rng = np.random.default_rng(seme)
    date = pd.date_range(*anni, freq="D")
    giorno_anno = date.day_of_year.to_numpy()
    stagione = np.cos(2 * np.pi * (giorno_anno - 200) / 365.25)
    tmax = 15 + 12 * stagione + rng.normal(0, 3, len(date))
    tmin = tmax - 8 + rng.normal(0, 1.5, len(date))
    pioggia = rng.random(len(date)) < (0.22 - 0.05 * stagione)
    mm = np.where(pioggia, rng.exponential(6, len(date)), 0.0)
    neve = pioggia & (tmax < 3)
    codice = np.where(neve, 73, np.where(pioggia, 61, np.where(rng.random(len(date)) < 0.4, 0, 3)))
    return pd.DataFrame({"data": date, "tmax": tmax.round(1), "tmin": tmin.round(1),
                         "precipitazione": mm.round(1), "codice": codice})


def ingressi_finti(province=("MI", "MB", "TO"), da="2025-01-01", a="2026-11-30", seme=2) -> pd.DataFrame:
    """Ingressi giornalieri di un negozio per provincia (uno in più a MI): colonne data, store_key, province, visitors."""
    rng = np.random.default_rng(seme)
    date = pd.date_range(da, a, freq="D")
    righe = []
    for chiave, provincia in enumerate(list(province) + ["MI"], start=1):
        base = 300 + 100 * chiave
        settimana = np.array([0.8, 0.8, 0.9, 1.0, 1.2, 1.6, 1.0])[date.day_of_week]
        v = base * settimana * rng.normal(1, 0.12, len(date))
        righe.append(pd.DataFrame({"data": date, "store_key": chiave, "province": provincia, "visitors": v.round()}))
    return pd.concat(righe, ignore_index=True)


@pytest.fixture(scope="session")
def clima():
    return clima_finto()


@pytest.fixture(scope="session")
def ingressi():
    return ingressi_finti()
