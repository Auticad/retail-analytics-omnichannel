"""verifica-serving con un TensorFlow Serving finto: il "modello" restituisce metà della scala."""
import json

import numpy as np
import pandas as pd
import pytest

from previsioni import feature, servizio

NEGOZI = pd.DataFrame({"store_key": [1, 2], "store_code": ["MI01", "TO01"], "province": ["MI", "TO"]})
ORIGINE = pd.Timestamp("2026-12-04")


class Risposta:
    def __init__(self, uscite, stato=200):
        self.status_code, self._uscite, self.text = stato, uscite, "errore"

    def json(self):
        return {"outputs": self._uscite}


class Finto:
    def __init__(self, fattore=0.5):
        self.fattore, self.richieste = fattore, []

    def post(self, url, json, timeout):
        self.richieste.append(url)
        return Risposta([[self.fattore * r[0]] for r in json["inputs"]["scala"]])


def serie():
    date = pd.date_range("2025-06-01", ORIGINE + pd.Timedelta(days=1), freq="D")   # un giorno oltre l'origine
    rng = np.random.default_rng(3)
    return pd.concat([pd.DataFrame({"data": date, "store_key": n, "valore": rng.uniform(80, 120, len(date)).round(2)})
                      for n in (1, 2)], ignore_index=True)


def contratto(radice):
    cartella = radice / "vendite" / "senza_meteo" / "h7"
    cartella.mkdir(parents=True)
    (cartella / "contratto.json").write_text(json.dumps({
        "misura": "vendite", "variante": "senza_meteo", "orizzonte_giorni": 7, "dati_fino_al": "2026-12-03",
        "colonne_x": feature.colonne_x(False), "negozi": {"1": 0, "2": 1}}))


def righe_come_l_applicazione(s):
    """Le righe che l'applicazione scrive: serie tagliata all'origine, riferimento e valore del modello."""
    S = feature.serie_larga(s[s["data"] <= ORIGINE])
    S = pd.concat([S, pd.DataFrame(0.0, index=pd.date_range(ORIGINE + pd.Timedelta(days=1), periods=7), columns=S.columns)])
    t = feature.costruisci(S, 7, NEGOZI)
    t = t[t["data_target"] > ORIGINE]
    return pd.DataFrame({"store_id": t["store_key"], "forecast_date": t["data_target"], "measure": "vendite",
                         "horizon_days": 7, "reference_value": t["riferimento"].round(4),
                         "model_value": (0.5 * t["scala"]).round(4), "model_variant": "senza_meteo"}).reset_index(drop=True)


def test_parita_confermata_sulle_righe_dell_applicazione(tmp_path):
    contratto(tmp_path)
    s = serie()
    righe = righe_come_l_applicazione(s)
    esito = servizio.verifica_parita({"vendite": s}, NEGOZI, None, {"origin_date": ORIGINE}, righe,
                                     radice=tmp_path, sessione=Finto())
    assert esito["diverse"] == [] and esito["riferimento"] == 14 and esito["modello"] == 14


def test_una_riga_alterata_si_riconosce(tmp_path):
    contratto(tmp_path)
    s = serie()
    righe = righe_come_l_applicazione(s)
    righe.loc[0, "model_value"] *= 1.01
    righe.loc[1, "reference_value"] += 5
    esito = servizio.verifica_parita({"vendite": s}, NEGOZI, None, {"origin_date": ORIGINE}, righe,
                                     radice=tmp_path, sessione=Finto())
    assert len(esito["diverse"]) == 2


def test_modelli_a_confronto_con_la_cartella(tmp_path):
    contratto(tmp_path)
    uguale = lambda percorso, negozio, x, scala: 0.5 * scala.ravel().astype(float)
    esiti = servizio.verifica_modelli({"vendite": serie()}, NEGOZI, None, radice=tmp_path, sessione=Finto(), locale=uguale)
    assert [e["coincide"] for e in esiti] == [True] and esiti[0]["righe"] == 112
    esiti = servizio.verifica_modelli({"vendite": serie()}, NEGOZI, None, radice=tmp_path, sessione=Finto(0.51), locale=uguale)
    assert [e["coincide"] for e in esiti] == [False]


def test_errore_del_servizio_leggibile():
    class Rotto:
        def post(self, *a, **k):
            return Risposta([], 404)
    vuoto = np.zeros((1, 1))
    with pytest.raises(SystemExit, match="HTTP 404"):
        servizio.chiedi("http://x", "vendite_con_meteo_h7", vuoto, vuoto, vuoto, Rotto())
