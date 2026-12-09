"""Orchestrazione: per ogni misura, variante (senza/con meteo) e orizzonte addestra, confronta con il riferimento ed esporta."""
from __future__ import annotations

import json
import time
from pathlib import Path

import numpy as np
import pandas as pd

from previsioni import completezza, config, feature, modelli, valutazione


def profilo_orario(orari: pd.DataFrame, negozi: pd.DataFrame) -> dict:
    """Quota di ingressi di ogni ora sul totale del giorno, per negozio e giorno della settimana (0 = lunedì),
    sulla storia disponibile. Serve a distribuire sulle ore la previsione giornaliera degli ingressi."""
    t = orari.copy()
    t["giorno_sett"] = t["data"].dt.day_of_week
    codice = negozi.set_index("store_key")["store_code"]
    out: dict = {}
    for (negozio, gs), g in t.groupby(["store_key", "giorno_sett"]):
        per_ora = g.groupby("hour_of_day")["visitors"].sum().reindex(range(24), fill_value=0)
        totale = per_ora.sum()
        if totale > 0:
            out.setdefault(codice[negozio], {})[str(gs)] = [round(float(v), 6) for v in per_ora / totale]
    return out


def matrici(t: pd.DataFrame, colonne: list[str], indice_negozio: dict):
    """Ingressi del modello (store, x, scala) dalle righe costruite da feature.costruisci."""
    return (t["store_key"].map(indice_negozio).to_numpy().astype("int32").reshape(-1, 1),
            t[colonne].to_numpy().astype("float32"),
            t["scala"].to_numpy().astype("float32").reshape(-1, 1))


def esegui(serie: dict[str, pd.DataFrame], negozi: pd.DataFrame, meteo: pd.DataFrame | None,
           radice: Path = config.MODELLI, orizzonti=config.ORIZZONTI, epoche: int = 200, seme: int = config.SEME,
           giorni_prova: int = config.GIORNI_PROVA, verboso: int = 0) -> pd.DataFrame:
    """serie: {'vendite': lungo, 'ingressi': lungo} (colonne data, store_key, valore). meteo: weather_daily o None.
    Restituisce la tabella dei risultati (e la scrive in <radice>/risultati.csv)."""
    risultati = []
    indice_negozio = {int(k): i for i, k in enumerate(negozi["store_key"])}
    serie, fine = completezza.taglia(serie, negozi, meteo)
    for misura, lungo in serie.items():
        S = feature.serie_larga(lungo[lungo["store_key"].isin(indice_negozio)])
        ultimo = S.index.max()
        righe_valutate: dict[int, set] = {}                # le due varianti si devono giudicare sulle stesse righe
        for variante in ("senza_meteo", "con_meteo"):
            if variante == "con_meteo" and meteo is None:
                continue
            con_meteo = variante == "con_meteo"
            for h in orizzonti:
                inizio = time.time()
                righe = feature.costruisci(S, h, negozi, meteo if con_meteo else None)
                addestramento, prova = feature.separa(righe, ultimo, giorni_prova)
                if len(addestramento) < 200 or prova.empty:
                    raise SystemExit(f"{misura}/{variante}/h{h}: righe insufficienti (addestramento {len(addestramento)}, prova {len(prova)})")
                chiavi_prova = set(zip(prova["store_key"], prova["data_target"]))
                if righe_valutate.setdefault(h, chiavi_prova) != chiavi_prova:
                    raise SystemExit(f"{misura}/h{h}: le due varianti si valuterebbero su righe diverse "
                                     f"({len(righe_valutate[h])} e {len(chiavi_prova)}): mancano giorni di meteo nelle 8 settimane")
                colonne = feature.colonne_x(con_meteo)
                s_tr, x_tr, sc_tr = matrici(addestramento, colonne, indice_negozio)
                s_pr, x_pr, sc_pr = matrici(prova, colonne, indice_negozio)
                modello = modelli.addestra(len(indice_negozio), s_tr, x_tr, sc_tr, addestramento["y"].to_numpy(),
                                           epoche=epoche, seme=seme, date_target=addestramento["data_target"].to_numpy(),
                                           verboso=verboso)
                p = modelli.prevedi(modello, s_pr, x_pr, sc_pr)
                y = prova["y"].to_numpy()
                mape_m, esclusi = valutazione.mape(y, p)
                mape_r, _ = valutazione.mape(y, prova["riferimento"].to_numpy())
                wape_m = valutazione.wape(y, p)
                wape_r = valutazione.wape(y, prova["riferimento"].to_numpy())
                scelta = valutazione.scegli(mape_m, mape_r, wape_m, wape_r)
                contratto = {
                    "misura": misura, "variante": variante, "orizzonte_giorni": h, "unita": "EUR" if misura == "vendite" else "visitatori",
                    "ingressi_modello": {"store": "int32 [n,1]", "x": f"float32 [n,{len(colonne)}]", "scala": "float32 [n,1]"},
                    "uscita": "previsione float32 [n,1]",
                    "colonne_x": colonne,
                    "negozi": {str(k): i for k, i in indice_negozio.items()},
                    "scala": f"media dei {config.FINESTRA_MEDIA} giorni che terminano all'origine (giorno target - {h})",
                    "normalizzazione": "dentro il modello: x si passa grezzo",
                    "dati_fino_al": str(fine.date()),
                    "addestramento": {"ultimo_target": str(addestramento['data_target'].max().date()), "righe": len(addestramento)},
                    "prova": {"da": str(prova['data_target'].min().date()), "a": str(prova['data_target'].max().date()), "righe": len(prova)},
                    "mape_modello": round(mape_m, 4), "mape_riferimento": round(mape_r, 4),
                    "wape_modello": round(wape_m, 4), "wape_riferimento": round(wape_r, 4), "scelta": scelta,
                }
                modelli.esporta(modello, radice / misura / variante / f"h{h}", radice, contratto)
                risultati.append({
                    "misura": misura, "variante": variante, "orizzonte": h,
                    "righe_addestramento": len(addestramento), "righe_prova": len(prova), "esclusi_zero": esclusi,
                    "mape_modello": mape_m, "mape_riferimento": mape_r,
                    "wape_modello": wape_m, "wape_riferimento": wape_r,
                    "scelta": scelta, "seme": seme, "secondi": round(time.time() - inizio, 1),
                    "dati_fino_al": str(fine.date()),
                })
                print(f"  {misura:8s} {variante:11s} h={h:2d}  MAPE modello {mape_m:6.1%}  riferimento {mape_r:6.1%}  -> {scelta}"
                      f"  ({risultati[-1]['secondi']} s)", flush=True)
    tabella = pd.DataFrame(risultati)
    radice.mkdir(parents=True, exist_ok=True)
    tabella.to_csv(radice / "risultati.csv", index=False)
    return tabella


def scrivi_profilo(profilo: dict, radice: Path = config.MODELLI) -> Path:
    radice.mkdir(parents=True, exist_ok=True)
    percorso = radice / "profilo_orario_ingressi.json"
    percorso.write_text(json.dumps(profilo, indent=1), encoding="utf-8")
    return percorso


def verifica(serie: dict[str, pd.DataFrame], negozi: pd.DataFrame, meteo: pd.DataFrame | None,
             radice: Path = config.MODELLI, giorni_prova: int = config.GIORNI_PROVA, tolleranza: float = 2e-4) -> list[dict]:
    """Ricarica ogni SavedModel esportato dalla cartella, rifà le previsioni sulle 8 settimane di prova e confronta
    il MAPE con quello scritto in contratto.json al momento dell'addestramento. Le serie si tagliano alla data
    "dati_fino_al" del contratto, quindi i giorni arrivati dopo non spostano le 8 settimane; il confronto non vale
    se nel frattempo sono cambiati dati precedenti a quella data."""
    import tensorflow as tf
    from previsioni.valutazione import mape

    indice_negozio_tutti = {int(k): i for i, k in enumerate(negozi["store_key"])}
    esiti, cache = [], {}
    contratti = sorted(radice.glob("*/*/h*/contratto.json"))
    if not contratti:
        raise SystemExit(f"Nessun modello in {radice}: esegui prima  python -m previsioni addestra")
    for percorso in contratti:
        c = json.loads(percorso.read_text(encoding="utf-8"))
        misura, variante, h = c["misura"], c["variante"], c["orizzonte_giorni"]
        chiave = (misura, c.get("dati_fino_al"))
        if chiave not in cache:
            t = serie[misura][serie[misura]["store_key"].isin(indice_negozio_tutti)]
            if c.get("dati_fino_al"):
                t = completezza.fino_al(t, c["dati_fino_al"])
            cache[chiave] = feature.serie_larga(t)
        S = cache[chiave]
        con_meteo = variante == "con_meteo"
        righe = feature.costruisci(S, h, negozi, meteo if con_meteo else None)
        _, prova = feature.separa(righe, S.index.max(), giorni_prova)
        indice = {int(k): v for k, v in c["negozi"].items()}
        s, x, sc = matrici(prova, c["colonne_x"], indice)
        firma = tf.saved_model.load(str(percorso.parent / "1")).signatures["serving_default"]
        previsione = list(firma(store=tf.constant(s), x=tf.constant(x), scala=tf.constant(sc)).values())[0].numpy().ravel()
        ricalcolato = mape(prova["y"], previsione)[0]
        esiti.append({"modello": f"{misura}/{variante}/h{h}", "righe": len(prova), "mape_registrato": c["mape_modello"],
                      "mape_ricalcolato": round(ricalcolato, 4), "coincide": abs(ricalcolato - c["mape_modello"]) <= tolleranza})
        print(f"  {esiti[-1]['modello']:28s} registrato {c['mape_modello']:.4f}  ricalcolato {ricalcolato:.4f}  "
              f"{'ok' if esiti[-1]['coincide'] else 'DIVERSO'}", flush=True)
    return esiti
