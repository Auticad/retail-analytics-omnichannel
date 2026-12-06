"""Controlli su TensorFlow Serving e sulle previsioni scritte dall'applicazione (fase 13, giorno 2).

1. modelli: ogni modello pubblicato dal container deve rispondere come il SavedModel della cartella ml/modelli;
2. parità: le righe dell'ultimo calcolo operativo (tabella forecast) si rifanno qui in Python, dalle serie del
   database, e si confrontano: riferimento stagionale e risposta del container sulle variabili calcolate in Python.
"""
from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pandas as pd
import requests
from sqlalchemy import text

from previsioni import completezza, config, dati, feature
from previsioni.addestramento import matrici

URL = "http://localhost:8501"
TOLLERANZA_MODELLO = 1e-4        # relativa: container e libreria Python possono arrotondare in modo diverso
TOLLERANZA_RIFERIMENTO = 1e-3    # assoluta: reference_value è salvato con 4 decimali


def nome_modello(misura: str, variante: str, h: int) -> str:
    return f"{misura}_{variante}_h{h}"


def chiedi(url: str, nome: str, negozio, x, scala, sessione=requests) -> np.ndarray:
    corpo = {"inputs": {"store": negozio.tolist(), "x": x.tolist(), "scala": scala.tolist()}}
    risposta = sessione.post(f"{url.rstrip('/')}/v1/models/{nome}:predict", json=corpo, timeout=30)
    if risposta.status_code != 200:
        raise SystemExit(f"{nome}: TensorFlow Serving ha risposto HTTP {risposta.status_code} {risposta.text[:200]}")
    return np.asarray(risposta.json()["outputs"], dtype=float).ravel()


def da_cartella(percorso: Path, negozio, x, scala) -> np.ndarray:
    import tensorflow as tf
    firma = tf.saved_model.load(str(percorso)).signatures["serving_default"]
    uscita = firma(store=tf.constant(negozio), x=tf.constant(x), scala=tf.constant(scala))
    return list(uscita.values())[0].numpy().ravel().astype(float)


def scarto_massimo(a: np.ndarray, b: np.ndarray) -> float:
    """Differenza relativa massima fra due serie di previsioni."""
    return float(np.max(np.abs(a - b) / np.maximum(np.abs(b), 1.0))) if len(a) else 0.0


def verifica_modelli(serie, negozi, meteo, url=URL, radice: Path = config.MODELLI, sessione=requests,
                     locale=da_cartella, giorni_prova: int = config.GIORNI_PROVA) -> list[dict]:
    contratti = sorted(radice.glob("*/*/h*/contratto.json"))
    if not contratti:
        raise SystemExit(f"Nessun modello in {radice}: esegui prima  python -m previsioni addestra")
    esiti, cache = [], {}
    for percorso in contratti:
        c = json.loads(percorso.read_text(encoding="utf-8"))
        misura, variante, h = c["misura"], c["variante"], c["orizzonte_giorni"]
        if misura not in cache:
            t = serie[misura]
            cache[misura] = feature.serie_larga(completezza.fino_al(t, c["dati_fino_al"]))
        S = cache[misura]
        righe = feature.costruisci(S, h, negozi, meteo if variante == "con_meteo" else None)
        _, prova = feature.separa(righe, S.index.max(), giorni_prova)
        indice = {int(k): v for k, v in c["negozi"].items()}
        negozio, x, scala = matrici(prova, c["colonne_x"], indice)
        nome = nome_modello(misura, variante, h)
        if prova.empty:
            raise SystemExit(f"{nome}: nessuna riga di prova (weather_daily non copre le 8 settimane del contratto?)")
        scarto = scarto_massimo(chiedi(url, nome, negozio, x, scala, sessione),
                                locale(percorso.parent / "1", negozio, x, scala))
        esiti.append({"modello": nome, "righe": len(prova), "scarto": scarto, "coincide": scarto <= TOLLERANZA_MODELLO})
        print(f"  {nome:28s} {len(prova):4d} righe  scarto massimo {scarto:.1e}  "
              f"{'ok' if esiti[-1]['coincide'] else 'DIVERSO'}", flush=True)
    return esiti


def ultimo_calcolo(motore):
    """(riga di forecast_run, righe di forecast) dell'ultimo calcolo operativo."""
    corse = pd.read_sql(text("SELECT * FROM forecast_run WHERE run_type = 'OPERATIVA' ORDER BY id DESC LIMIT 1"), motore)
    if corse.empty:
        return None, None
    corsa = corse.iloc[0]
    righe = pd.read_sql(text("SELECT * FROM forecast WHERE run_id = :id"), motore, params={"id": int(corsa["id"])})
    righe["forecast_date"] = pd.to_datetime(righe["forecast_date"])
    for colonna in ("forecast_value", "reference_value", "model_value"):
        righe[colonna] = pd.to_numeric(righe[colonna])
    return corsa, righe


def verifica_parita(serie, negozi, meteo, corsa, righe: pd.DataFrame, url=URL, radice: Path = config.MODELLI,
                    sessione=requests) -> dict:
    origine = pd.Timestamp(corsa["origin_date"])
    conteggi = {"righe": len(righe), "riferimento": 0, "modello": 0, "scarto_riferimento": 0.0,
                "scarto_modello": 0.0, "diverse": []}
    for misura, gruppo_misura in righe.groupby("measure"):
        S = feature.serie_larga(completezza.fino_al(serie[misura], origine))
        S = S.reindex(pd.date_range(S.index.min(), origine, freq="D"))
        for negozio in S.columns:
            primo = S[negozio].first_valid_index()
            S.loc[primo:, negozio] = S.loc[primo:, negozio].fillna(0.0)
        # i giorni da prevedere valgono zero: servono solo ad avere le righe, il valore non entra negli ingressi
        futuri = pd.date_range(origine + pd.Timedelta(days=1), origine + pd.Timedelta(days=28), freq="D")
        S = pd.concat([S, pd.DataFrame(0.0, index=futuri, columns=S.columns)])
        for h, gruppo in gruppo_misura.groupby("horizon_days"):
            base = feature.costruisci(S, int(h), negozi, None)
            unite = gruppo.merge(base[["store_key", "data_target", "riferimento"]],
                                 left_on=["store_id", "forecast_date"], right_on=["store_key", "data_target"], how="left")
            scarti = (unite["reference_value"] - unite["riferimento"]).abs()
            conteggi["riferimento"] += int(scarti.notna().sum())
            conteggi["scarto_riferimento"] = max(conteggi["scarto_riferimento"], float(scarti.max()))
            for r in unite[~(scarti <= TOLLERANZA_RIFERIMENTO)].itertuples():
                conteggi["diverse"].append(f"riferimento {misura} negozio {r.store_id} {r.forecast_date.date()}")
            for variante, con_valore in gruppo.dropna(subset=["model_value"]).groupby("model_variant"):
                percorso = radice / misura / variante / f"h{int(h)}" / "contratto.json"
                c = json.loads(percorso.read_text(encoding="utf-8"))
                tabella = feature.costruisci(S, int(h), negozi, meteo if variante == "con_meteo" else None)
                scelte = con_valore.merge(tabella, left_on=["store_id", "forecast_date"],
                                          right_on=["store_key", "data_target"], how="left")
                if scelte[c["colonne_x"]].isna().any().any():
                    raise SystemExit(f"{misura}/{variante}/h{h}: in Python mancano righe (meteo non presente in "
                                     "weather_daily?)")
                indice = {int(k): v for k, v in c["negozi"].items()}
                s, x, sc = matrici(scelte, c["colonne_x"], indice)
                dal_container = chiedi(url, nome_modello(misura, variante, int(h)), s, x, sc, sessione)
                salvati = scelte["model_value"].to_numpy(dtype=float)
                relativi = np.abs(salvati - dal_container) / np.maximum(np.abs(dal_container), 1.0)
                conteggi["modello"] += len(salvati)
                conteggi["scarto_modello"] = max(conteggi["scarto_modello"], float(relativi.max()))
                for i in np.flatnonzero(relativi > TOLLERANZA_MODELLO):
                    r = scelte.iloc[i]
                    conteggi["diverse"].append(f"modello {misura} negozio {r['store_id']} {r['forecast_date'].date()}")
    return conteggi


def esegui(motore, url=URL, radice: Path = config.MODELLI) -> bool:
    negozi = dati.negozi(motore, config.CANALE)
    serie = {m: dati.serie_giornaliera(motore, m, config.CANALE) for m in ("vendite", "ingressi")}
    serie = {m: t[t["store_key"].isin(set(negozi["store_key"]))] for m, t in serie.items()}
    meteo = dati.meteo(motore)
    print(f"1. Modelli pubblicati su {url} a confronto con la cartella {radice}")
    modelli = verifica_modelli(serie, negozi, meteo, url, radice)
    buoni = sum(e["coincide"] for e in modelli)
    print(f"{buoni} modelli su {len(modelli)} coincidono\n")
    corsa, righe = ultimo_calcolo(motore)
    if corsa is None:
        print("2. Nessun calcolo operativo in forecast_run: avvia le previsioni e ripeti il controllo")
        return False
    print(f"2. Ultimo calcolo operativo: n. {corsa['id']}, origine {corsa['origin_date']}, {len(righe)} righe")
    p = verifica_parita(serie, negozi, meteo, corsa, righe, url, radice)
    print(f"   riferimento: {p['riferimento']} righe confrontate, scarto massimo {p['scarto_riferimento']:.1e}")
    print(f"   modello:     {p['modello']} righe confrontate, scarto relativo massimo {p['scarto_modello']:.1e}")
    for d in p["diverse"][:10]:
        print("   DIVERSO:", d)
    esito = buoni == len(modelli) and not p["diverse"] and p["riferimento"] == len(righe)
    print("Parità confermata" if esito else f"Parità NON confermata ({len(p['diverse'])} righe diverse)")
    return esito
