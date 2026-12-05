"""Storico meteo SINTETICO per provincia, legato agli ingressi già generati.

Perché sintetico: vendite e ingressi storici del progetto sono generati, non reali. Il tempo che ha fatto davvero in
quei giorni non c'entrerebbe con loro, e un modello addestrato su meteo vero e dati inventati non imparerebbe nulla.

Come si costruisce, provincia per provincia:
  1. scostamento degli ingressi: per ogni giorno, quanto gli ingressi dei negozi della provincia sono sotto o sopra
     l'atteso (media mobile centrata a 29 giorni per il giorno della settimana), in unità di deviazione standard (z);
  2. giorni di precipitazione: per ogni mese di calendario si sceglie il numero di giorni che il clima reale della
     provincia prevede (statistiche da Open-Meteo, vedi clima.py), dando la precedenza ai giorni con z basso
     (ingressi sotto l'atteso) più un rumore: pioggia più probabile quando gli ingressi sono bassi, mai certa;
  3. millimetri, temperature e categoria dai valori medi mensili reali, con persistenza giorno su giorno ricavata
     dai dati reali; la media di ogni mese di calendario è riportata esattamente alla media climatica.

Conseguenza da tenere presente: il legame meteo -> ingressi è COSTRUITO da questo script (forza FORZA_LEGAME). Un
modello che usa il meteo e migliora lo ritrova per costruzione: non è una scoperta sul mondo reale.
"""
from __future__ import annotations

import numpy as np
import pandas as pd

from previsioni import config

FORZA_LEGAME = 0.8      # peso dello scostamento degli ingressi sulla scelta dei giorni di precipitazione (z -> priorità)


def scostamento_ingressi(ingressi: pd.DataFrame) -> pd.DataFrame:
    """Scostamento standardizzato (z) degli ingressi, un valore per provincia e giorno.

    `ingressi`: colonne data (Timestamp), store_key, province, visitors (totale del giorno). I giorni a zero
    (chiusura) non entrano nel calcolo e valgono z = 0.
    """
    s = ingressi.pivot_table(index="data", columns="store_key", values="visitors", aggfunc="sum")
    s = s.reindex(pd.date_range(s.index.min(), s.index.max(), freq="D"))
    mobile = s.where(s > 0).rolling(29, center=True, min_periods=15).mean()
    grezzo = s.where(s > 0) / mobile
    fattore = grezzo.groupby(grezzo.index.day_of_week).transform("mean")
    rapporto = (s.where(s > 0) / (mobile * fattore))
    provincia = ingressi.drop_duplicates("store_key").set_index("store_key")["province"]
    per_provincia = rapporto.T.groupby(provincia.reindex(rapporto.columns)).mean().T
    z = (per_provincia - per_provincia.mean()) / per_provincia.std()
    return z.fillna(0.0)


def _persistenza(n: int, phi: float, rng: np.random.Generator) -> np.ndarray:
    """Serie AR(1) a varianza unitaria."""
    e = rng.standard_normal(n)
    a = np.empty(n)
    a[0] = e[0]
    scala = np.sqrt(1 - phi ** 2)
    for i in range(1, n):
        a[i] = phi * a[i - 1] + scala * e[i]
    return a


def genera(statistiche: dict, ingressi: pd.DataFrame, seme: int = config.SEME,
           forza: float = FORZA_LEGAME) -> pd.DataFrame:
    """Meteo sintetico per ogni provincia presente sia nelle statistiche sia negli ingressi.

    Restituisce: province, weather_date, temp_min, temp_max, rain_mm, category.
    """
    rng = np.random.default_rng(seme)
    z = scostamento_ingressi(ingressi)
    pezzi = []
    for provincia in sorted(set(statistiche) & set(z.columns)):
        st, zp = statistiche[provincia], z[provincia]
        date_ = zp.index
        n = len(date_)
        mesi = date_.month.to_numpy()
        a = _persistenza(n, st["persistenza"], rng)
        eps = rng.standard_normal(n)
        punteggio = -forza * zp.to_numpy() + rng.standard_normal(n)

        categoria = np.full(n, "nuvoloso", dtype=object)
        pioggia_mm = np.zeros(n)
        tmax, tmin = np.empty(n), np.empty(n)
        for m in range(1, 13):
            idx = np.flatnonzero(mesi == m)
            if len(idx) == 0:
                continue
            sm = st["mesi"][m]
            n_prec = int(round(sm["p_prec"] * len(idx)))
            prec = idx[np.argsort(-punteggio[idx])[:n_prec]]
            asciutti = np.setdiff1d(idx, prec)
            if n_prec:
                n_neve = int(round(sm["f_neve"] * n_prec))
                neve = rng.choice(prec, size=n_neve, replace=False) if n_neve else np.array([], dtype=int)
                categoria[prec] = "pioggia"
                categoria[neve] = "neve"
                mm = rng.exponential(sm["mm_medio"], size=n_prec)
                mm = mm * (sm["mm_medio"] / mm.mean())
                pioggia_mm[prec] = np.maximum(np.round(mm, 1), 0.1)
            n_sereni = int(round(sm["p_sereno_asciutti"] * len(asciutti)))
            if n_sereni:
                sereni = rng.choice(asciutti, size=n_sereni, replace=False)
                categoria[sereni] = "sereno"
            classe = np.where(categoria[idx] == "neve", "neve", np.where(categoria[idx] == "pioggia", "pioggia", "asciutto"))
            mu_max = np.array([sm["tmax_classe"][c] for c in classe])
            mu_min = np.array([sm["tmin_classe"][c] for c in classe])
            rho = sm["rho"]
            tmax[idx] = mu_max + sm["sd_tmax"] * a[idx]
            tmin[idx] = mu_min + sm["sd_tmin"] * (rho * a[idx] + np.sqrt(1 - rho ** 2) * eps[idx])
            tmax[idx] += sm["tmax_media"] - tmax[idx].mean()      # la media del mese torna alla media climatica
            tmin[idx] += sm["tmin_media"] - tmin[idx].mean()
        tmin = np.minimum(tmin, tmax - 0.1)
        pezzi.append(pd.DataFrame({
            "province": provincia, "weather_date": date_.date,
            "temp_min": np.round(tmin, 1), "temp_max": np.round(tmax, 1),
            "rain_mm": np.round(pioggia_mm, 1), "category": categoria,
        }))
    if not pezzi:
        raise ValueError("Nessuna provincia in comune tra statistiche climatiche e ingressi")
    return pd.concat(pezzi, ignore_index=True)


def verifica_taratura(meteo: pd.DataFrame, statistiche: dict) -> pd.DataFrame:
    """Confronto mese per mese tra meteo generato e medie climatiche: una riga per provincia e mese con la
    differenza delle temperature massime e minime (°C), dei giorni di precipitazione (giorni) e dei millimetri
    medi per giorno di precipitazione (%)."""
    m = meteo.copy()
    m["mese"] = pd.to_datetime(m["weather_date"]).dt.month
    righe = []
    for (provincia, mese), g in m.groupby(["province", "mese"]):
        sm = statistiche[provincia]["mesi"][int(mese)]
        prec = g[g["category"].isin(["pioggia", "neve"])]
        atteso_giorni = sm["p_prec"] * len(g)
        mm = prec["rain_mm"].mean() if len(prec) else np.nan
        righe.append({
            "provincia": provincia, "mese": int(mese), "giorni": len(g),
            "d_tmax": g["temp_max"].mean() - sm["tmax_media"],
            "d_tmin": g["temp_min"].mean() - sm["tmin_media"],
            "d_giorni_prec": len(prec) - atteso_giorni,
            "d_mm_pct": 100 * (mm / sm["mm_medio"] - 1) if len(prec) else np.nan,
        })
    return pd.DataFrame(righe)


def entro_tolleranze(confronto: pd.DataFrame) -> bool:
    """Criterio del piano: meteo storico entro le medie climatiche della provincia."""
    ok = (confronto["d_tmax"].abs() <= 0.2) & (confronto["d_tmin"].abs() <= 0.5) & (confronto["d_giorni_prec"].abs() <= 1.0)
    ok &= confronto["d_mm_pct"].abs().fillna(0) <= 15
    return bool(ok.all())
