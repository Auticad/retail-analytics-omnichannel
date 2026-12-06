"""Riga di comando.

  python -m previsioni meteo scarica            scarica il clima di riferimento (Open-Meteo) nella cache CSV
  python -m previsioni meteo genera [--seme N]  genera il meteo sintetico legato agli ingressi e lo salva in CSV
  python -m previsioni meteo carica             scrive il CSV in weather_daily (source = SINTETICO)
  python -m previsioni addestra [--epoche N]    addestra, confronta ed esporta i modelli
  python -m previsioni verifica                 ricarica i modelli esportati e ricalcola il MAPE sulle 8 settimane
  python -m previsioni confronta CARTELLA...    MAPE medio, minimo e massimo su più addestramenti (semi diversi)
  python -m previsioni verifica-serving         confronta TensorFlow Serving e la tabella forecast con Python
"""
from __future__ import annotations

import argparse
import time
from pathlib import Path

import pandas as pd
from sqlalchemy import text

from previsioni import clima, completezza, config, dati, meteo_sintetico


def _csv_meteo():
    return config.DATI / "meteo_sintetico.csv"


def meteo_scarica(args):
    for provincia in config.PROVINCE:
        destinazione = clima.scarica(provincia, forza=args.forza)
        print(f"{provincia}: {destinazione}")
        time.sleep(1)   # una richiesta al secondo: cortesia verso il servizio gratuito


def meteo_genera(args):
    from previsioni.db import motore
    statistiche = {p: clima.statistiche_mensili(clima.leggi_cache(p)) for p in config.PROVINCE}
    ingressi = dati.ingressi_con_provincia(motore(), config.CANALE)
    meteo = meteo_sintetico.genera(statistiche, ingressi, seme=args.seme, forza=args.forza_legame)
    confronto = meteo_sintetico.verifica_taratura(meteo, statistiche)
    print("Scostamenti massimi dalla media climatica (mese di calendario):",
          f"tmax {confronto['d_tmax'].abs().max():.2f} °C, tmin {confronto['d_tmin'].abs().max():.2f} °C, "
          f"giorni di precipitazione {confronto['d_giorni_prec'].abs().max():.2f}, millimetri {confronto['d_mm_pct'].abs().max():.1f} %")
    if not meteo_sintetico.entro_tolleranze(confronto):
        raise SystemExit("Taratura fuori tolleranza: il CSV non è stato scritto. Controlla le statistiche climatiche.")
    config.DATI.mkdir(parents=True, exist_ok=True)
    meteo.to_csv(_csv_meteo(), index=False)
    print(f"Meteo sintetico: {len(meteo)} righe, {meteo['province'].nunique()} province, "
          f"dal {meteo['weather_date'].min()} al {meteo['weather_date'].max()} -> {_csv_meteo()}")


SQL_CARICA = text("""
    INSERT INTO weather_daily (province, weather_date, temp_min, temp_max, rain_mm, category, source)
    VALUES (:province, :weather_date, :temp_min, :temp_max, :rain_mm, :category, 'SINTETICO') AS nuovo
    ON DUPLICATE KEY UPDATE
        temp_min = IF(weather_daily.source = 'SINTETICO', nuovo.temp_min, weather_daily.temp_min),
        temp_max = IF(weather_daily.source = 'SINTETICO', nuovo.temp_max, weather_daily.temp_max),
        rain_mm  = IF(weather_daily.source = 'SINTETICO', nuovo.rain_mm,  weather_daily.rain_mm),
        category = IF(weather_daily.source = 'SINTETICO', nuovo.category, weather_daily.category)""")


def meteo_carica(args):
    from previsioni.db import motore
    if not _csv_meteo().exists():
        raise SystemExit("Manca il meteo generato: esegui prima  python -m previsioni meteo genera")
    t = pd.read_csv(_csv_meteo())
    righe = t.to_dict("records")
    with motore().begin() as connessione:
        for i in range(0, len(righe), 2000):
            connessione.execute(SQL_CARICA, righe[i:i + 2000])
        n = connessione.execute(text("SELECT source, COUNT(*) FROM weather_daily GROUP BY source")).fetchall()
    print("weather_daily dopo il caricamento:", {s: c for s, c in n})


def addestra(args):
    from previsioni import addestramento   # importa TensorFlow: solo quando serve
    from previsioni.db import motore
    m = motore()
    negozi = dati.negozi(m, config.CANALE)
    serie = {misura: dati.serie_giornaliera(m, misura, config.CANALE) for misura in args.misure}
    meteo = dati.meteo(m)
    if meteo.empty:
        print("weather_daily è vuota: si addestrano solo i modelli senza meteo")
        meteo = None
    else:
        fonti = ", ".join(sorted(meteo["source"].unique()))
        print(f"Meteo in uso: fonte {fonti}")
    print(f"{len(negozi)} negozi, misure {', '.join(args.misure)}, orizzonti {args.orizzonti}")
    tabella = addestramento.esegui(serie, negozi, meteo, orizzonti=tuple(args.orizzonti), epoche=args.epoche, seme=args.seme)
    if "ingressi" in serie:
        orari = completezza.fino_al(dati.ingressi_orari(m, config.CANALE), tabella["dati_fino_al"].iloc[0])
        percorso = addestramento.scrivi_profilo(addestramento.profilo_orario(orari, negozi))
        print(f"Profilo orario degli ingressi: {percorso}")
    pd.set_option("display.width", 160)
    mostra = tabella.pivot_table(index=["misura", "variante"], columns="orizzonte", values="mape_modello")
    print("\nMAPE del modello sulle ultime 8 settimane (i giorni a zero sono esclusi):")
    print((mostra * 100).round(1).astype(str) + " %")
    print(f"\nRisultati: {config.MODELLI / 'risultati.csv'}")


def verifica(args):
    from previsioni import addestramento
    from previsioni.db import motore
    m = motore()
    negozi = dati.negozi(m, config.CANALE)
    serie = {misura: dati.serie_giornaliera(m, misura, config.CANALE) for misura in ("vendite", "ingressi")}
    meteo = dati.meteo(m)
    esiti = addestramento.verifica(serie, negozi, None if meteo.empty else meteo)
    sbagliati = [e["modello"] for e in esiti if not e["coincide"]]
    print(f"\n{len(esiti) - len(sbagliati)} modelli su {len(esiti)} coincidono con il MAPE registrato")
    if sbagliati:
        raise SystemExit("Diversi: " + ", ".join(sbagliati) + "  (se sono arrivati dati nuovi dopo l'addestramento, riaddestra)")


def confronta(args):
    """Mette insieme i risultati.csv di più addestramenti (uno per seme): serve a capire quanto vale il rumore
    dovuto al seme, prima di leggere come un effetto una differenza fra due varianti."""
    tabelle, date = [], {}
    for cartella in args.cartelle:
        t = pd.read_csv(Path(cartella).expanduser() / "risultati.csv")
        date[cartella] = str(t["dati_fino_al"].iloc[0]) if "dati_fino_al" in t else "non registrata"
        if len(set(date.values())) > 1:
            raise SystemExit("Addestramenti su dati diversi, non confrontabili: "
                             + "; ".join(f"{k} fino al {v}" for k, v in date.items()) + ". Riaddestra tutti i semi.")
        tabelle.append(t.set_index(["misura", "variante", "orizzonte"])[["mape_modello", "mape_riferimento"]])
    mape = pd.concat([t["mape_modello"] for t in tabelle], axis=1)
    out = pd.DataFrame({"mape_medio": mape.mean(axis=1), "minimo": mape.min(axis=1), "massimo": mape.max(axis=1),
                        "ampiezza": mape.max(axis=1) - mape.min(axis=1),
                        "riferimento": tabelle[0]["mape_riferimento"]}) * 100
    pd.set_option("display.width", 160)
    print(f"{len(tabelle)} addestramenti. MAPE in %, sulle ultime 8 settimane:")
    print(out.round(1).to_string())
    print(f"\nAmpiezza media dovuta al seme: {out['ampiezza'].mean():.1f} punti percentuali: "
          "differenze più piccole fra due varianti non si distinguono dal rumore.")


def verifica_serving(args):
    from previsioni import servizio
    from previsioni.db import motore
    if not servizio.esegui(motore(), args.url):
        raise SystemExit(1)


def main(argomenti=None):
    p = argparse.ArgumentParser(prog="previsioni")
    sotto = p.add_subparsers(dest="comando", required=True)
    meteo = sotto.add_parser("meteo").add_subparsers(dest="azione", required=True)
    s = meteo.add_parser("scarica"); s.add_argument("--forza", action="store_true", help="riscarica anche se la cache esiste"); s.set_defaults(f=meteo_scarica)
    g = meteo.add_parser("genera"); g.add_argument("--seme", type=int, default=config.SEME)
    g.add_argument("--forza-legame", type=float, default=meteo_sintetico.FORZA_LEGAME); g.set_defaults(f=meteo_genera)
    c = meteo.add_parser("carica"); c.set_defaults(f=meteo_carica)
    a = sotto.add_parser("addestra")
    a.add_argument("--misure", nargs="+", choices=["vendite", "ingressi"], default=["vendite", "ingressi"])
    a.add_argument("--orizzonti", nargs="+", type=int, default=list(config.ORIZZONTI))
    a.add_argument("--epoche", type=int, default=200); a.add_argument("--seme", type=int, default=config.SEME)
    a.set_defaults(f=addestra)
    sotto.add_parser("verifica").set_defaults(f=verifica)
    cf = sotto.add_parser("confronta"); cf.add_argument("cartelle", nargs="+"); cf.set_defaults(f=confronta)
    vs = sotto.add_parser("verifica-serving"); vs.add_argument("--url", default="http://localhost:8501")
    vs.set_defaults(f=verifica_serving)
    args = p.parse_args(argomenti)
    args.f(args)
