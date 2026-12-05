import pandas as pd
import pytest

from previsioni import completezza

NEGOZI = pd.DataFrame({"store_key": [1, 2, 3], "store_code": ["MI01", "MI02", "TO01"], "province": ["MI", "MI", "TO"]})


def serie(da="2026-11-01", a="2026-12-03", negozi=(1, 2, 3)) -> pd.DataFrame:
    date = pd.date_range(da, a, freq="D")
    return pd.concat([pd.DataFrame({"data": date, "store_key": n, "valore": 100.0}) for n in negozi], ignore_index=True)


def riga(data, negozio, valore):
    return pd.DataFrame({"data": [pd.Timestamp(data)], "store_key": [negozio], "valore": [valore]})


def meteo(a="2026-12-03"):
    date = pd.date_range("2026-11-01", a, freq="D")
    return pd.concat([pd.DataFrame({"data": date, "province": p}) for p in ("MI", "TO")], ignore_index=True)


def test_dati_completi_restano_invariati():
    s = {"vendite": serie(), "ingressi": serie()}
    tagliate, fine = completezza.taglia(s, NEGOZI, meteo())
    assert fine == pd.Timestamp("2026-12-03") and len(tagliate["vendite"]) == len(s["vendite"])


def test_il_giorno_con_un_solo_negozio_si_esclude_da_tutte_le_misure():
    s = {"vendite": pd.concat([serie(), riga("2026-12-04", 2, 1.5)]), "ingressi": serie()}
    tagliate, fine = completezza.taglia(s, NEGOZI, None)
    assert fine == pd.Timestamp("2026-12-03")
    assert all(t["data"].max() == fine for t in tagliate.values())


def test_basta_una_misura_incompleta():
    s = {"vendite": serie(), "ingressi": serie(a="2026-12-02")}
    assert completezza.ultimo_giorno_completo(s, NEGOZI) == (pd.Timestamp("2026-12-02"), 1)


def test_un_negozio_non_ancora_aperto_non_blocca():
    t = pd.concat([serie(negozi=(1, 2)), serie(da="2026-11-20", negozi=(3,))])
    assert completezza.ultimo_giorno_completo({"vendite": t}, NEGOZI)[1] == 0


def test_il_meteo_piu_corto_limita_la_data():
    messaggi = []
    _, fine = completezza.taglia({"vendite": serie()}, NEGOZI, meteo(a="2026-11-30"), stampa=messaggi.append)
    assert fine == pd.Timestamp("2026-11-30") and any("ATTENZIONE" in m for m in messaggi)


def test_troppi_giorni_incompleti_fermano_con_il_nome_del_negozio():
    t = pd.concat([serie(a="2026-12-12", negozi=(1, 2)), serie(negozi=(3,))])
    with pytest.raises(SystemExit, match="TO01"):
        completezza.ultimo_giorno_completo({"vendite": t}, NEGOZI)
