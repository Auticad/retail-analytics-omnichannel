import numpy as np
import pandas as pd

from previsioni import clima, meteo_sintetico as ms
from tests.conftest import clima_finto, ingressi_finti

STAT = {p: clima.statistiche_mensili(clima_finto(seme=i)) for i, p in enumerate(("MI", "MB", "TO"), start=1)}


def test_taratura_sul_clima():
    meteo = ms.genera(STAT, ingressi_finti())
    confronto = ms.verifica_taratura(meteo, STAT)
    assert ms.entro_tolleranze(confronto), confronto[confronto["d_tmax"].abs() > 0.2]
    assert len(confronto) == 3 * 12


def test_valori_ammessi_dalla_tabella():
    meteo = ms.genera(STAT, ingressi_finti())
    assert (meteo["temp_min"] <= meteo["temp_max"]).all()
    assert set(meteo["category"]) <= {"sereno", "nuvoloso", "pioggia", "neve"}
    prec = meteo["category"].isin(["pioggia", "neve"])
    assert (meteo.loc[prec, "rain_mm"] >= 0.1).all() and (meteo.loc[~prec, "rain_mm"] == 0).all()
    assert meteo[["province", "weather_date"]].duplicated().sum() == 0
    assert meteo["temp_max"].between(-40, 55).all() and (meteo["rain_mm"] < 999).all()


def test_pioggia_piu_probabile_con_ingressi_bassi():
    ingressi = ingressi_finti()
    meteo = ms.genera(STAT, ingressi)
    z = ms.scostamento_ingressi(ingressi)
    medie = []
    for prov in STAT:
        m = meteo[meteo["province"] == prov].set_index(pd.to_datetime(meteo[meteo["province"] == prov]["weather_date"]))
        zz = z[prov].reindex(m.index)
        piove = m["category"].isin(["pioggia", "neve"])
        medie.append(zz[piove].mean() - zz[~piove].mean())
    assert all(d < -0.2 for d in medie), medie          # nei giorni di precipitazione gli ingressi sono sotto l'atteso


def test_senza_legame_nessuna_differenza():
    ingressi = ingressi_finti()
    meteo = ms.genera(STAT, ingressi, forza=0.0)
    z = ms.scostamento_ingressi(ingressi)
    for prov in STAT:
        m = meteo[meteo["province"] == prov].set_index(pd.to_datetime(meteo[meteo["province"] == prov]["weather_date"]))
        piove = m["category"].isin(["pioggia", "neve"])
        zz = z[prov].reindex(m.index)
        assert abs(zz[piove].mean() - zz[~piove].mean()) < 0.25


def test_stesso_seme_stesso_risultato():
    a = ms.genera(STAT, ingressi_finti(), seme=7)
    b = ms.genera(STAT, ingressi_finti(), seme=7)
    c = ms.genera(STAT, ingressi_finti(), seme=8)
    pd.testing.assert_frame_equal(a, b)
    assert not a["temp_max"].equals(c["temp_max"])


def test_giorni_a_zero_non_contano():
    ingressi = ingressi_finti()
    ingressi.loc[ingressi["data"] == "2025-12-25", "visitors"] = 0
    z = ms.scostamento_ingressi(ingressi)
    assert z.loc["2025-12-25"].abs().max() < 3 and not z.isna().any().any()
