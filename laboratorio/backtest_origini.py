"""Fase 13, giorno 3: modello contro riferimento su piu' settimane (sola lettura dei dati, scrive solo ricostruzioni).

Il confronto del 8/12 copre una sola settimana (9-15/11, 84 righe per misura). In validazione la scelta del modello
per le vendite a 7 giorni si regge su un margine minimo (MAPE 17,00% contro 17,66% sulle 8 settimane 9/10-3/12).
Qui si ripete il confronto per ogni settimana della finestra di prova: per ogni origine O si chiede la ricostruzione
(POST /api/v1/forecast/reconstructions?origin=O, che sostituisce SOLO le ricostruzioni dei 7 giorni O+1..O+7 e non tocca
le previsioni operative) e si legge GET /api/v1/kpi/forecast per quei 7 giorni.

Origini predefinite: 11/10, 18/10, 25/10, 1/11, 8/11, 15/11, 22/11, 29/11 (la prima e' a meno di 60 giorni dall'8/12 e il
primo giorno previsto, 12/10, e' dopo l'ultimo giorno di addestramento, 8/10; l'ultimo giorno previsto, 6/12, ha il
consuntivo gia' caricato). Ogni ricostruzione dura circa un minuto e mezzo: in tutto 10-15 minuti.

Uso (dalla cartella retail-analytics\\laboratorio):
    $env:RETAIL_API_KEY = Read-Host "Chiave API n8n" -MaskInput
    python backtest_origini.py --solo-lettura    # prima: legge quanto c'e' gia', senza ricostruire
    python backtest_origini.py                   # poi: ricostruisce le 8 settimane e confronta
Solo libreria standard di Python. Richiede confronto_modello_riferimento.py nella stessa cartella.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import urllib.error
import urllib.request
from datetime import date, timedelta
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from confronto_modello_riferimento import analizza, metriche  # noqa: E402

ORIGINI = ["2026-10-11", "2026-10-18", "2026-10-25", "2026-11-01", "2026-11-08", "2026-11-15", "2026-11-22", "2026-11-29"]


def chiama(base: str, chiave: str, metodo: str, percorso: str, parametri: dict | None = None):
    url = base + percorso
    if parametri:
        url += "?" + "&".join(f"{k}={v}" for k, v in parametri.items())
    richiesta = urllib.request.Request(url, method=metodo, headers={"X-API-Key": chiave},
                                       data=b"" if metodo == "POST" else None)
    try:
        with urllib.request.urlopen(richiesta, timeout=900) as r:
            testo = r.read().decode("utf-8")
            return json.loads(testo) if testo else None
    except urllib.error.HTTPError as e:
        sys.exit(f"{metodo} {percorso} -> HTTP {e.code}: {e.read().decode('utf-8', 'replace')[:400]}")
    except urllib.error.URLError as e:
        sys.exit(f"{metodo} {percorso} -> non raggiungibile ({e.reason}): l'applicazione e' avviata?")


def riga_settimana(origine: str, previsioni: list[dict], misura: str) -> dict | None:
    """Confronta modello e riferimento, sulle sole righe che hanno entrambi i valori e il consuntivo."""
    righe = [p for p in previsioni if p["measure"] == misura and p.get("actual") is not None
             and p.get("modelValue") not in (None, 0) and p.get("referenceValue") not in (None, 0)]
    if not righe:
        return None
    mod = metriche([(float(p["modelValue"]), float(p["actual"])) for p in righe])
    rif = metriche([(float(p["referenceValue"]), float(p["actual"])) for p in righe])
    vicino = sum(1 for p in righe if abs(float(p["actual"]) - float(p["modelValue"])) < abs(float(p["actual"]) - float(p["referenceValue"])))
    return {"origine": origine, "n": len(righe), "wape_modello": mod["wape"], "wape_riferimento": rif["wape"],
            "errore_netto_modello": mod["errore_con_segno_totale"], "errore_netto_riferimento": rif["errore_con_segno_totale"],
            "modello_piu_vicino": vicino}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--url", default="http://localhost:8081")
    ap.add_argument("--solo-lettura", action="store_true", help="non ricostruisce: legge quanto c'e' gia'")
    ap.add_argument("--origini", nargs="*", default=ORIGINI)
    ap.add_argument("--uscita", default=str(Path(__file__).resolve().parent.parent.parent / "dati" / "backtest-origini.json"))
    args = ap.parse_args()
    base = args.url.rstrip("/")
    if ":8082" in base:
        sys.exit("Questo script e' per l'applicazione normale (8081), non per il laboratorio")
    chiave = os.environ.get("RETAIL_API_KEY")
    if not chiave:
        sys.exit("Imposta la chiave tecnica di n8n: $env:RETAIL_API_KEY = Read-Host 'Chiave API n8n' -MaskInput")
    salute = json.load(urllib.request.urlopen(base + "/actuator/health", timeout=30))
    print(f"salute: {salute.get('status')}")
    if salute.get("status") != "UP":
        sys.exit("L'applicazione non e' UP: nessuna richiesta")

    tutte: list[dict] = []
    settimane: dict[str, list] = {"vendite": [], "ingressi": []}
    for origine in args.origini:
        o = date.fromisoformat(origine)
        da, a = (o + timedelta(days=1)).isoformat(), (o + timedelta(days=7)).isoformat()
        if not args.solo_lettura:
            corsa = chiama(base, chiave, "POST", "/api/v1/forecast/reconstructions", {"origin": origine})
            print(f"origine {origine}: ricostruite {corsa['rows']} righe, dal modello {corsa['modelRows']}, "
                  f"saltate {corsa['skippedRows']}, meteo {corsa['weather']}, serving {corsa['serving']}")
            if corsa["modelRows"] == 0:
                print("  ATTENZIONE: nessuna riga dal modello in questa settimana")
        previsioni = chiama(base, chiave, "GET", "/api/v1/kpi/forecast", {"from": da, "to": a})["rows"]
        tutte.extend(previsioni)
        for misura in settimane:
            r = riga_settimana(origine, previsioni, misura)
            if r:
                settimane[misura].append(r)

    esito = {"settimane": settimane}
    for misura in settimane:
        sw = settimane[misura]
        print(f"\n{misura.upper()}  (WAPE: errore assoluto totale / consuntivo totale; errore netto: + = previsione sotto il consuntivo)")
        print(f"  {'origine':<11}{'n':>4}  {'WAPE mod.':>10}{'WAPE rif.':>10}  {'netto mod.':>11}{'netto rif.':>11}  {'mod. piu vicino':>16}")
        for r in sw:
            print(f"  {r['origine']:<11}{r['n']:>4}  {r['wape_modello']:>9}%{r['wape_riferimento']:>9}%  "
                  f"{r['errore_netto_modello']:>+10}%{r['errore_netto_riferimento']:>+10}%  {r['modello_piu_vicino']:>8} su {r['n']}")
        if sw:
            vinte = sum(1 for r in sw if r["wape_modello"] < r["wape_riferimento"])
            print(f"  settimane in cui il modello ha il WAPE piu' basso: {vinte} su {len(sw)}")
    complessivo = analizza(tutte)
    for misura, e in complessivo.items():
        m, r = e["modello"], e["riferimento_stesse_righe_del_modello"]
        if m.get("n"):
            print(f"\nTOTALE {misura.upper()} ({m['n']} righe): WAPE modello {m['wape']}% contro riferimento {r['wape']}%; "
                  f"mediana {m['mediana_assoluta']}% contro {r['mediana_assoluta']}%; "
                  f"errore netto {m['errore_con_segno_totale']:+}% contro {r['errore_con_segno_totale']:+}%; "
                  f"modello piu' vicino in {e['modello_piu_vicino'][0]} righe su {e['modello_piu_vicino'][1]}")
    esito["totale"] = complessivo
    destinazione = Path(args.uscita)
    destinazione.parent.mkdir(parents=True, exist_ok=True)
    destinazione.write_text(json.dumps(esito, indent=1, ensure_ascii=False), encoding="utf-8")
    print(f"\nrisultati completi: {destinazione}")


if __name__ == "__main__":
    main()
