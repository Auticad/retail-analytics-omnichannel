"""Ultimo giorno completo: le serie si fermano lì, per tutte le misure e per entrambe le varianti.

Un giorno in coda con pochi negozi (importazione non ancora arrivata, vendite di prova in cassa) altrimenti finisce
nelle 8 settimane di prova: i negozi senza righe valgono zero, un importo molto piccolo fa esplodere il MAPE e la
variante con meteo, che quel giorno non lo ha, viene valutata su righe diverse.

Un giorno è completo se, in ogni misura, ogni negozio già aperto ha un valore maggiore di zero. Si controlla solo la
coda delle serie: un giorno parziale in mezzo alla storia non viene riconosciuto."""
from __future__ import annotations

import pandas as pd

from previsioni import feature

MASSIMO_GIORNI_SCARTATI = 7      # oltre non è una coda incompleta ma un problema nei dati: ci si ferma


def _mancanti(S: pd.DataFrame, giorno: pd.Timestamp) -> list:
    """Negozi già aperti a quella data che quel giorno non hanno un valore maggiore di zero."""
    aperti = [n for n in S.columns if S[n].first_valid_index() <= giorno]
    if giorno not in S.index:
        return aperti
    return [n for n in aperti if not S.at[giorno, n] > 0]


def ultimo_giorno_completo(serie: dict[str, pd.DataFrame], negozi: pd.DataFrame,
                           massimo_scartati: int = MASSIMO_GIORNI_SCARTATI) -> tuple[pd.Timestamp, int]:
    """Restituisce (ultimo giorno completo in tutte le misure, giorni successivi da scartare)."""
    chiavi = set(negozi["store_key"])
    larghe = {m: feature.serie_larga(t[t["store_key"].isin(chiavi)]) for m, t in serie.items()}
    fine = max(S.index.max() for S in larghe.values())
    for scartati in range(massimo_scartati + 1):
        giorno = fine - pd.Timedelta(days=scartati)
        if not any(_mancanti(S, giorno) for S in larghe.values()):
            return giorno, scartati
    codice = negozi.set_index("store_key")["store_code"] if "store_code" in negozi else None
    dettagli = "; ".join(
        f"{m}: mancano {', '.join(str(codice[n] if codice is not None else n) for n in _mancanti(S, fine))}"
        for m, S in larghe.items() if _mancanti(S, fine))
    raise SystemExit(f"Nessun giorno completo negli ultimi {massimo_scartati + 1} giorni fino al {fine.date()} "
                     f"({dettagli}). Controlla le importazioni, o disattiva i negozi chiusi.")


def ultimo_giorno_con_meteo(meteo: pd.DataFrame, negozi: pd.DataFrame, entro: pd.Timestamp) -> pd.Timestamp:
    """Ultimo giorno, non successivo a 'entro', in cui tutte le province dei negozi hanno il meteo."""
    province = set(negozi["province"])
    m = meteo[meteo["province"].isin(province) & (meteo["data"] <= entro)]
    quante = m.groupby("data")["province"].nunique()
    coperti = quante[quante == len(province)]
    if coperti.empty:
        raise SystemExit(f"weather_daily non ha nessun giorno con tutte le province entro il {entro.date()}")
    return coperti.index.max()


def taglia(serie: dict[str, pd.DataFrame], negozi: pd.DataFrame, meteo: pd.DataFrame | None,
           stampa=print) -> tuple[dict[str, pd.DataFrame], pd.Timestamp]:
    """Taglia tutte le serie alla stessa data: l'ultimo giorno completo e, se c'è il meteo, coperto dal meteo."""
    giorno, scartati = ultimo_giorno_completo(serie, negozi)
    if scartati:
        stampa(f"Giorni in coda incompleti, esclusi: {scartati} (ultimo giorno completo {giorno.date()})")
    if meteo is not None:
        coperto = ultimo_giorno_con_meteo(meteo, negozi, giorno)
        if coperto < giorno:
            stampa(f"ATTENZIONE: il meteo si ferma al {coperto.date()}: esclusi altri {(giorno - coperto).days} "
                   "giorni di dati, per confrontare le due varianti sulle stesse righe")
            giorno = coperto
    stampa(f"Dati usati fino al {giorno.date()}")
    return {m: fino_al(t, giorno) for m, t in serie.items()}, giorno


def fino_al(t: pd.DataFrame, giorno) -> pd.DataFrame:
    return t[t["data"] <= pd.Timestamp(giorno)]
