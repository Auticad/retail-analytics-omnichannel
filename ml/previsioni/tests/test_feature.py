import numpy as np
import pandas as pd
import pytest

from previsioni import feature


def serie_lineare(giorni=900, negozi=(1, 2), inizio="2025-01-01"):
    idx = pd.date_range(inizio, periods=giorni, freq="D")
    return pd.DataFrame({n: 100.0 * n + np.arange(giorni) for n in negozi}, index=idx)


NEGOZI = pd.DataFrame({"store_key": [1, 2], "province": ["MI", "TO"]})


@pytest.mark.parametrize("h,distanza", [(7, 7), (16, 21), (28, 28)])
def test_valori_attesi_su_serie_lineare(h, distanza):
    S = serie_lineare()
    r = feature.costruisci(S, h, NEGOZI)
    riga = r[(r["store_key"] == 1) & (r["data_target"] == pd.Timestamp("2027-04-01") - pd.Timedelta(days=200))].iloc[0]
    d = (riga["data_target"] - S.index[0]).days
    assert riga["y"] == 100 + d
    assert distanza >= h and distanza % 7 == 0 and distanza - 7 < h
    origine = d - h
    scala = 100 + np.mean(np.arange(origine - 27, origine + 1))
    assert riga["scala"] == pytest.approx(scala)
    assert riga["l1"] * riga["scala"] == pytest.approx(100 + d - distanza)
    assert riga["l4"] * riga["scala"] == pytest.approx(100 + d - distanza - 21)


def test_nessuna_perdita_di_informazione_futura():
    """Le variabili di una riga non cambiano se si modifica tutto ciò che viene dopo l'origine (target - h)."""
    S = serie_lineare()
    for h in (7, 16, 28):
        base = feature.costruisci(S, h, NEGOZI)
        target = pd.Timestamp("2026-03-12")
        origine = target - pd.Timedelta(days=h)
        S2 = S.copy()
        S2.loc[origine + pd.Timedelta(days=1):] += 1e6
        modificata = feature.costruisci(S2, h, NEGOZI)
        a = base[base["data_target"] == target].drop(columns="y").reset_index(drop=True)
        b = modificata[modificata["data_target"] == target].drop(columns="y").reset_index(drop=True)
        pd.testing.assert_frame_equal(a, b)


def test_riferimento_stagionale_e_ripiego():
    S = serie_lineare(giorni=800)
    r = feature.costruisci(S, 7, NEGOZI)
    primo_anno = r[r["ha364"] == 0.0]
    assert len(primo_anno) and np.allclose(primo_anno["riferimento"], primo_anno["l1"] * primo_anno["scala"])
    con = r[r["ha364"] == 1.0]
    assert len(con) and (con["riferimento"] > 0).all()
    riga = con[con["data_target"] >= "2026-03-01"].iloc[0]      # da qui c'è anche la media dell'anno prima
    # crescita recente = scala / media 28 giorni di un anno prima (limitata a 0,5-2)
    atteso = min(2.0, max(0.5, riga["scala"] / (riga["scala"] - 364)))
    assert riga["crescita"] == pytest.approx(atteso, rel=1e-6)
    assert riga["riferimento"] == pytest.approx((riga["y"] - 364) * atteso, rel=1e-6)


def test_meteo_entra_solo_nella_variante_con_meteo():
    S = serie_lineare()
    giorni = pd.date_range(S.index[0], S.index[-1], freq="D")
    meteo = pd.concat([pd.DataFrame({"province": p, "data": giorni, "temp_min": 5.0, "temp_max": 12.0, "rain_mm": 0.0,
                                     "category": "sereno"}) for p in ("MI", "TO")])
    senza = feature.costruisci(S, 7, NEGOZI)
    con = feature.costruisci(S, 7, NEGOZI, meteo)
    assert not set(feature.COLONNE_METEO) & set(senza.columns) or "tmax" not in senza.columns
    assert set(feature.colonne_x(True)) <= set(con.columns) and len(con) == len(senza)
    assert len(feature.colonne_x(True)) == len(feature.colonne_x(False)) + len(feature.COLONNE_METEO)


def test_giorni_senza_meteo_escono_dalla_variante_con_meteo():
    S = serie_lineare()
    giorni = pd.date_range(S.index[0], S.index[-1] - pd.Timedelta(days=10), freq="D")
    meteo = pd.DataFrame({"province": "MI", "data": giorni, "temp_min": 5.0, "temp_max": 12.0, "rain_mm": 0.0, "category": "sereno"})
    con = feature.costruisci(S, 7, NEGOZI, meteo)
    assert set(con["store_key"]) == {1}               # TO non ha meteo: nessuna riga


def test_separa_ultime_otto_settimane():
    S = serie_lineare()
    r = feature.costruisci(S, 7, NEGOZI)
    ultimo = S.index.max()
    tr, pr = feature.separa(r, ultimo)
    assert pr["data_target"].min() == ultimo - pd.Timedelta(days=55) and pr["data_target"].max() == ultimo
    assert tr["data_target"].max() < pr["data_target"].min()


def test_serie_larga_zeri_e_nan():
    lungo = pd.DataFrame({"data": pd.to_datetime(["2025-01-03", "2025-01-05", "2025-01-02"]), "store_key": [1, 1, 2], "valore": [10.0, 20.0, 5.0]})
    w = feature.serie_larga(lungo)
    assert np.isnan(w.loc["2025-01-02", 1]) and w.loc["2025-01-04", 1] == 0.0 and w.loc["2025-01-02", 2] == 5.0
    assert w.loc["2025-01-05", 2] == 0.0           # dopo la prima data i giorni senza righe valgono zero


def test_un_anno_prima_a_zero_non_azzera_il_riferimento_e_la_festa_resta_chiusa():
    date_ = pd.date_range("2025-10-01", "2026-12-31", freq="D")
    valori = pd.Series(100.0, index=date_)
    valori[pd.Timestamp("2025-12-25")] = 0.0
    S = pd.DataFrame({1: valori})
    S.loc["2026-12-04":] = 0.0                       # giorni futuri
    t = feature.costruisci(S, 28, pd.DataFrame({"store_key": [1], "province": ["MI"]})).set_index("data_target")
    # 24/12/2026: 364 giorni prima c'è il 25/12/2025, chiuso: si ripiega sulle settimane precedenti
    assert t.loc["2026-12-24", "riferimento"] == pytest.approx(100.0)
    # 25/12/2026: il negozio era chiuso a Natale dell'anno prima
    assert t.loc["2026-12-25", "riferimento"] == 0.0
