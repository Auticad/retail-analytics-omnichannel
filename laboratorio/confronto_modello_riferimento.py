"""Fase 13, giorno 3: modello contro riferimento sulle STESSE righe (sola lettura).

Il confronto con il laboratorio non basta: i dati sono diversi. Qui si confrontano, sugli stessi 9-15/11 e sugli
stessi dati di sviluppo, la previsione del modello e quella del riferimento stagionale, leggendo
GET /api/v1/kpi/forecast (nessuna scrittura, nessuna ricostruzione). Serve che la ricostruzione con origine 8/11
sia gia' stata fatta (confronto_sviluppo.py senza --solo-lettura).

Per ogni misura: scostamento assoluto mediano, WAPE (somma degli errori assoluti / somma del consuntivo),
errore con segno (negativo = previsione sopra il consuntivo; positivo = sotto), quota di righe oltre 20, 25 e 35%
per la previsione mostrata, e dove esiste il modello quante volte e' piu' vicino del riferimento.

Uso (dalla cartella retail-analytics\\laboratorio):
    $env:RETAIL_API_KEY = Read-Host "Chiave API n8n" -MaskInput
    python confronto_modello_riferimento.py
Solo libreria standard di Python.
"""
from __future__ import annotations

import argparse
import json
import os
import statistics
import sys
import urllib.error
import urllib.request
from pathlib import Path

DA, A = "2026-11-09", "2026-11-15"
SOGLIE = (20, 25, 35)


def pct(consuntivo: float, previsto: float) -> float:
    """Stessa convenzione dell'API: (consuntivo - previsto) / previsto, in percentuale."""
    return (consuntivo - previsto) / previsto * 100.0


def quote(valori: list[float]) -> dict:
    n = len(valori)
    return {f">{s}%": (sum(1 for v in valori if abs(v) > s), n) for s in SOGLIE}


def metriche(coppie: list[tuple[float, float]]) -> dict:
    """coppie = (previsto, consuntivo)."""
    if not coppie:
        return {"n": 0}
    dev = [pct(a, f) for f, a in coppie if f]
    err_ass = sum(abs(a - f) for f, a in coppie)
    tot = sum(a for _, a in coppie)
    return {
        "n": len(dev),
        "mediana_assoluta": round(statistics.median(abs(d) for d in dev), 1),
        "mediana_con_segno": round(statistics.median(dev), 1),
        "wape": round(100 * err_ass / tot, 1) if tot else None,
        "errore_con_segno_totale": round(100 * sum(a - f for f, a in coppie) / tot, 1) if tot else None,
        "oltre_soglia": quote(dev),
    }


def analizza(previsioni: list[dict]) -> dict:
    esito: dict = {}
    for misura in ("vendite", "ingressi"):
        righe = [p for p in previsioni if p["measure"] == misura and p.get("actual") is not None
                 and p.get("forecast") not in (None, 0)]
        mostrata = [(float(p["forecast"]), float(p["actual"])) for p in righe]
        riferimento = [(float(p["referenceValue"]), float(p["actual"])) for p in righe
                       if p.get("referenceValue") not in (None, 0)]
        con_modello = [p for p in righe if p.get("modelValue") not in (None, 0) and p.get("referenceValue") not in (None, 0)]
        modello = [(float(p["modelValue"]), float(p["actual"])) for p in con_modello]
        rif_stesse = [(float(p["referenceValue"]), float(p["actual"])) for p in con_modello]
        piu_vicino = sum(1 for p in con_modello
                         if abs(float(p["actual"]) - float(p["modelValue"])) < abs(float(p["actual"]) - float(p["referenceValue"])))
        esito[misura] = {
            "mostrata": metriche(mostrata),
            "riferimento_tutte": metriche(riferimento),
            "modello": metriche(modello),
            "riferimento_stesse_righe_del_modello": metriche(rif_stesse),
            "modello_piu_vicino": [piu_vicino, len(con_modello)],
        }
    return esito


def stampa(esito: dict) -> None:
    for misura, e in esito.items():
        print(f"\n{misura.upper()}")
        for chiave in ("mostrata", "riferimento_tutte", "modello", "riferimento_stesse_righe_del_modello"):
            m = e[chiave]
            if not m.get("n"):
                print(f"  {chiave:<38} nessuna riga")
                continue
            q = " ".join(f"{s} {a}/{b}" for s, (a, b) in m["oltre_soglia"].items())
            print(f"  {chiave:<38} n {m['n']:>3}  mediana {m['mediana_assoluta']:>5}%  WAPE {m['wape']:>5}%  "
                  f"errore netto {m['errore_con_segno_totale']:+.1f}%  oltre soglia: {q}")
        a, b = e["modello_piu_vicino"]
        if b:
            print(f"  modello piu' vicino al consuntivo del riferimento: {a} righe su {b}")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--url", default="http://localhost:8081")
    ap.add_argument("--uscita", default=str(Path(__file__).resolve().parent.parent.parent / "dati" / "confronto-modello-riferimento.json"))
    args = ap.parse_args()
    base = args.url.rstrip("/")
    if ":8082" in base:
        sys.exit("Questo script e' per l'applicazione normale (8081), non per il laboratorio")
    chiave = os.environ.get("RETAIL_API_KEY")
    if not chiave:
        sys.exit("Imposta la chiave tecnica di n8n: $env:RETAIL_API_KEY = Read-Host 'Chiave API n8n' -MaskInput")
    richiesta = urllib.request.Request(f"{base}/api/v1/kpi/forecast?from={DA}&to={A}", headers={"X-API-Key": chiave})
    try:
        with urllib.request.urlopen(richiesta, timeout=120) as r:
            previsioni = json.loads(r.read().decode("utf-8"))["rows"]
    except urllib.error.HTTPError as e:
        sys.exit(f"GET /api/v1/kpi/forecast -> HTTP {e.code}: {e.read().decode('utf-8', 'replace')[:400]}")
    except urllib.error.URLError as e:
        sys.exit(f"non raggiungibile ({e.reason}): l'applicazione e' avviata?")
    print(f"righe lette: {len(previsioni)} ({DA}..{A}); dal modello: "
          f"{sum(1 for p in previsioni if p.get('forecastSource') == 'modello')}")
    if not any(p.get("forecastSource") == "modello" for p in previsioni):
        print("ATTENZIONE: nessuna riga dal modello: fai prima la ricostruzione (confronto_sviluppo.py senza --solo-lettura).")
    esito = analizza(previsioni)
    stampa(esito)
    destinazione = Path(args.uscita)
    destinazione.parent.mkdir(parents=True, exist_ok=True)
    destinazione.write_text(json.dumps(esito, indent=1, ensure_ascii=False), encoding="utf-8")
    print(f"\nrisultati completi: {destinazione}")


if __name__ == "__main__":
    main()
