from datetime import date

import pandas as pd

from previsioni.calendario import COLONNE_CALENDARIO, e_festivo, pasqua, variabili_calendario


def test_pasqua_date_note():
    # date di Pasqua verificabili su qualsiasi calendario
    assert pasqua(2024) == date(2024, 3, 31)
    assert pasqua(2025) == date(2025, 4, 20)
    assert pasqua(2026) == date(2026, 4, 5)


def test_festivi():
    assert e_festivo(date(2026, 12, 25)) and e_festivo(date(2026, 4, 6))      # Natale e Pasquetta
    assert e_festivo(date(2026, 6, 2)) and e_festivo(date(2026, 8, 15))
    assert not e_festivo(date(2026, 12, 24)) and not e_festivo(date(2026, 4, 5))  # la domenica di Pasqua è domenica, non è in elenco


def test_variabili():
    v = variabili_calendario(pd.Series(pd.to_datetime(["2026-12-24", "2026-12-25"])))
    assert list(v.columns) == COLONNE_CALENDARIO
    assert v.loc[0, "vigilia"] == 1.0 and v.loc[0, "festivo"] == 0.0
    assert v.loc[1, "festivo"] == 1.0
    assert v.loc[0, "wd3"] == 1.0 and v[[f"wd{k}" for k in range(7)]].sum(axis=1).eq(1.0).all()   # giovedì 24/12/2026
