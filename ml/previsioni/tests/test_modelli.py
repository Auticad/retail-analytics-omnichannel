import json

import numpy as np
import pandas as pd
import pytest

pytest.importorskip("tensorflow")
import tensorflow as tf

from previsioni import addestramento, clima, feature, meteo_sintetico as ms
from tests.conftest import clima_finto, ingressi_finti


@pytest.fixture(scope="module")
def esperimento(tmp_path_factory):
    ingressi = ingressi_finti(da="2025-01-01", a="2026-08-31")
    negozi = ingressi.drop_duplicates("store_key")[["store_key", "province"]].assign(store_code=lambda t: "N" + t["store_key"].astype(str))
    lungo = ingressi.rename(columns={"visitors": "valore"})[["data", "store_key", "valore"]]
    stat = {p: clima.statistiche_mensili(clima_finto(seme=i)) for i, p in enumerate(("MI", "MB", "TO"), start=1)}
    meteo = ms.genera(stat, ingressi).rename(columns={"weather_date": "data", "category": "category"})
    meteo["data"] = pd.to_datetime(meteo["data"])
    radice = tmp_path_factory.mktemp("modelli")
    tabella = addestramento.esegui({"ingressi": lungo}, negozi, meteo, radice=radice, orizzonti=(7, 16), epoche=60, seme=3)
    return radice, tabella, lungo, negozi, meteo


def test_tabella_dei_risultati(esperimento):
    radice, tabella, *_ = esperimento
    assert len(tabella) == 4 and set(tabella["variante"]) == {"senza_meteo", "con_meteo"}
    # serie costruita con rumore indipendente del 12 %: un modello che funziona sta poco sopra quel rumore
    assert tabella["mape_modello"].between(0.05, 0.16).all(), tabella[["variante", "orizzonte", "mape_modello"]]
    assert (tabella["mape_modello"] <= tabella["mape_riferimento"] * 1.05).all()
    assert (tabella["righe_prova"] > 0).all() and set(tabella["scelta"]) <= {"modello", "riferimento"}
    assert (radice / "risultati.csv").exists()


def test_savedmodel_ricaricato_da_le_stesse_previsioni(esperimento):
    radice, tabella, lungo, negozi, meteo = esperimento
    cartella = radice / "ingressi" / "con_meteo" / "h7"
    contratto = json.loads((cartella / "contratto.json").read_text(encoding="utf-8"))
    assert contratto["colonne_x"] == feature.colonne_x(True) and contratto["orizzonte_giorni"] == 7
    S = feature.serie_larga(lungo)
    righe = feature.costruisci(S, 7, negozi, meteo)
    _, prova = feature.separa(righe, S.index.max())
    indice = {int(k): v for k, v in contratto["negozi"].items()}
    s = prova["store_key"].map(indice).to_numpy().astype("int32").reshape(-1, 1)
    x = prova[contratto["colonne_x"]].to_numpy().astype("float32")
    sc = prova["scala"].to_numpy().astype("float32").reshape(-1, 1)
    caricato = tf.saved_model.load(str(cartella / "1"))
    firma = caricato.signatures["serving_default"]
    assert set(firma.structured_input_signature[1]) == {"store", "x", "scala"}
    uscita = firma(store=tf.constant(s), x=tf.constant(x), scala=tf.constant(sc))
    p = list(uscita.values())[0].numpy().ravel()
    assert p.shape == (len(prova),) and np.isfinite(p).all() and (p >= 0).all()
    # stessa cifra del confronto registrato nel contratto
    from previsioni.valutazione import mape
    assert mape(prova["y"], p)[0] == pytest.approx(contratto["mape_modello"], abs=2e-4)


def test_senza_meteo_la_variante_con_meteo_non_si_addestra(tmp_path):
    ingressi = ingressi_finti(da="2025-01-01", a="2026-06-30")
    negozi = ingressi.drop_duplicates("store_key")[["store_key", "province"]].assign(store_code="x")
    lungo = ingressi.rename(columns={"visitors": "valore"})[["data", "store_key", "valore"]]
    t = addestramento.esegui({"ingressi": lungo}, negozi, None, radice=tmp_path, orizzonti=(7,), epoche=2)
    assert list(t["variante"]) == ["senza_meteo"]


def test_esporta_rifiuta_percorsi_fuori_dalla_radice(tmp_path):
    from previsioni import modelli
    with pytest.raises(ValueError):
        modelli.esporta(object(), tmp_path / "altra" / "h7", tmp_path / "radice", {})


def test_profilo_orario():
    t = pd.DataFrame({"data": pd.to_datetime(["2026-01-05"] * 3), "store_key": 1, "hour_of_day": [9, 10, 11], "visitors": [10, 30, 60]})
    negozi = pd.DataFrame({"store_key": [1], "store_code": ["MI01"]})
    p = addestramento.profilo_orario(t, negozi)
    quote = p["MI01"]["0"]                       # 5 gennaio 2026 è un lunedì
    assert len(quote) == 24 and quote[9] == pytest.approx(0.1) and quote[11] == pytest.approx(0.6) and sum(quote) == pytest.approx(1.0, abs=1e-5)


def test_verifica_ricarica_i_modelli_e_coincide(esperimento):
    radice, tabella, lungo, negozi, meteo = esperimento
    esiti = addestramento.verifica({"ingressi": lungo}, negozi, meteo, radice=radice)
    assert len(esiti) == 4 and all(e["coincide"] for e in esiti)
    # con i dati cambiati (ultimo mese tolto) le 8 settimane si spostano: il confronto deve accorgersene
    accorciata = lungo[lungo["data"] <= lungo["data"].max() - pd.Timedelta(days=30)]
    diversi = addestramento.verifica({"ingressi": accorciata}, negozi, meteo, radice=radice)
    assert not all(e["coincide"] for e in diversi)


def test_confronta_mette_insieme_piu_addestramenti(esperimento, capsys):
    from previsioni import cli
    radice = esperimento[0]
    cli.main(["confronta", str(radice), str(radice)])
    uscita = capsys.readouterr().out
    assert "2 addestramenti" in uscita and "ingressi" in uscita and "Ampiezza media" in uscita


def test_giorno_parziale_in_coda_non_entra_nella_prova(tmp_path, capsys):
    ingressi = ingressi_finti(da="2025-01-01", a="2026-06-30")
    negozi = ingressi.drop_duplicates("store_key")[["store_key", "province"]].assign(store_code=lambda t: "N" + t["store_key"].astype(str))
    lungo = ingressi.rename(columns={"visitors": "valore"})[["data", "store_key", "valore"]]
    stat = {p: clima.statistiche_mensili(clima_finto(seme=i)) for i, p in enumerate(("MI", "MB", "TO"), start=1)}
    meteo = ms.genera(stat, ingressi).rename(columns={"weather_date": "data"})
    meteo["data"] = pd.to_datetime(meteo["data"])
    # come nel caso reale: un giorno in più solo nelle vendite, un solo negozio, importo minimo
    parziale = pd.DataFrame({"data": [pd.Timestamp("2026-07-01")], "store_key": [1], "valore": [3.0]})
    serie = {"vendite": pd.concat([lungo, parziale]), "ingressi": lungo}
    t = addestramento.esegui(serie, negozi, meteo, radice=tmp_path / "a", orizzonti=(7,), epoche=2)
    assert set(t["dati_fino_al"]) == {"2026-06-30"} and (t["esclusi_zero"] == 0).all()
    assert t["righe_prova"].nunique() == 1
    assert (t.groupby("misura")["mape_riferimento"].nunique() == 1).all()
    assert all(e["coincide"] for e in addestramento.verifica(serie, negozi, meteo, radice=tmp_path / "a"))
    # due addestramenti su date diverse non si confrontano
    corte = {m: s[s["data"] <= pd.Timestamp("2026-06-20")] for m, s in serie.items()}
    addestramento.esegui(corte, negozi, meteo, radice=tmp_path / "b", orizzonti=(7,), epoche=2)
    from previsioni import cli
    with pytest.raises(SystemExit, match="non confrontabili"):
        cli.main(["confronta", str(tmp_path / "a"), str(tmp_path / "b")])
