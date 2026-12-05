import numpy as np
import pandas as pd
import pytest

from previsioni import clima as modulo
from tests.conftest import clima_finto


RISPOSTA = {"daily": {"time": ["2024-01-01", "2024-01-02"], "temperature_2m_max": [5.1, 7.0],
                      "temperature_2m_min": [-1.0, 0.5], "precipitation_sum": [0.0, 3.4], "weather_code": [0, 63]}}


def test_analizza_risposta():
    t = modulo.analizza_risposta(RISPOSTA)
    assert list(t.columns) == modulo.COLONNE and len(t) == 2
    assert t["data"].iloc[0] == pd.Timestamp("2024-01-01")


@pytest.mark.parametrize("risposta", [{}, {"daily": {"time": []}}, {"daily": {"time": ["2024-01-01"], "temperature_2m_max": [None],
                                      "temperature_2m_min": [None], "precipitation_sum": [0], "weather_code": [0]}}])
def test_risposta_inattesa(risposta):
    with pytest.raises(ValueError):
        modulo.analizza_risposta(risposta)


def test_categorie():
    assert [modulo.categoria_da_codice(c) for c in (0, 1, 2, 3, 45, 61, 80, 95, 73, 86, None)] == \
           ["sereno", "sereno", "nuvoloso", "nuvoloso", "nuvoloso", "pioggia", "pioggia", "pioggia", "neve", "neve", "nuvoloso"]


class SessioneFinta:
    def __init__(self):
        self.richieste = []

    def get(self, url, params, timeout):
        self.richieste.append(params)
        class R:
            status_code = 200
            def raise_for_status(self): pass
            def json(self): return RISPOSTA
        return R()


def test_scarica_usa_la_cache(tmp_path):
    sessione = SessioneFinta()
    percorso = modulo.scarica("MI", tmp_path, sessione=sessione)
    assert percorso.exists() and len(sessione.richieste) == 1
    p = sessione.richieste[0]
    assert p["daily"] == modulo.VARIABILI and p["timezone"] == "Europe/Rome" and p["start_date"] == "2015-01-01"
    modulo.scarica("MI", tmp_path, sessione=sessione)
    assert len(sessione.richieste) == 1               # seconda volta: dalla cache
    modulo.scarica("MI", tmp_path, forza=True, sessione=sessione)
    assert len(sessione.richieste) == 2
    assert len(modulo.leggi_cache("MI", tmp_path)) == 2


def test_statistiche_mensili():
    s = modulo.statistiche_mensili(clima_finto())
    assert set(s["mesi"]) == set(range(1, 13)) and 0 <= s["persistenza"] <= 0.95
    gennaio, luglio = s["mesi"][1], s["mesi"][7]
    assert gennaio["tmax_media"] < luglio["tmax_media"]
    assert 0 < gennaio["p_prec"] < 1 and gennaio["mm_medio"] > 0
    assert gennaio["f_neve"] > 0 and luglio["f_neve"] == 0
    assert set(gennaio["tmax_classe"]) == {"asciutto", "pioggia", "neve"}
