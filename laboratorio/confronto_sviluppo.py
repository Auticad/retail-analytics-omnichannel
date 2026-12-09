"""Fase 13, giorno 3: confronto del rumore di base fra laboratorio e applicazione normale (porta 8081).

Nel laboratorio, senza eventi (scenario "normale"), 44 righe su 168 hanno superato la soglia del 35%
(vendite 30/84, ingressi 14/84); tutte dal riferimento, nessuna dal modello. Questo script ripete lo stesso conteggio
sui dati di SVILUPPO per il 9-15/11, dove il modello e il meteo possono essere attivi.

ATTENZIONE: senza --solo-lettura chiede una ricostruzione con origine 8/11 (POST /api/v1/forecast/reconstructions).
La ricostruzione sostituisce solo altre ricostruzioni dei giorni 9-15/11 e non tocca le previsioni operative.
Da lanciare a ciclo serale concluso, con l'applicazione normale in servizio.

Uso (dalla cartella retail-analytics\\laboratorio):
    $env:RETAIL_API_KEY = Read-Host "Chiave API n8n" -MaskInput
    python confronto_sviluppo.py --solo-lettura      # prima: legge e basta
    python confronto_sviluppo.py                     # poi: ricostruisce e legge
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

ORIGINE = "2026-11-08"
DA, A = "2026-11-09", "2026-11-15"
LAB = {"confronti": 168, "anomalie": 44, "vendite": (30, 84), "ingressi": (14, 84)}


def chiama(base: str, chiave: str, metodo: str, percorso: str, parametri: dict | None = None):
    url = base + percorso
    if parametri:
        url += "?" + "&".join(f"{k}={v}" for k, v in parametri.items())
    richiesta = urllib.request.Request(url, method=metodo, headers={"X-API-Key": chiave},
                                       data=b"" if metodo == "POST" else None)
    try:
        with urllib.request.urlopen(richiesta, timeout=600) as r:
            testo = r.read().decode("utf-8")
            return json.loads(testo) if testo else None
    except urllib.error.HTTPError as e:
        sys.exit(f"{metodo} {percorso} -> HTTP {e.code}: {e.read().decode('utf-8', 'replace')[:400]}")
    except urllib.error.URLError as e:
        sys.exit(f"{metodo} {percorso} -> non raggiungibile ({e.reason}): l'applicazione e' avviata?")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--url", default="http://localhost:8081")
    ap.add_argument("--solo-lettura", action="store_true", help="non chiede la ricostruzione: legge quanto c'e' gia'")
    ap.add_argument("--uscita", default=str(Path(__file__).resolve().parent.parent.parent / "dati" / "confronto-sviluppo.json"))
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

    corsa = None
    if args.solo_lettura:
        print("solo lettura: nessuna ricostruzione richiesta")
    else:
        print(f"ricostruzione con origine {ORIGINE} (sostituisce solo le ricostruzioni dei giorni {DA}..{A})")
        corsa = chiama(base, chiave, "POST", "/api/v1/forecast/reconstructions", {"origin": ORIGINE})
        print(f"  righe {corsa['rows']}, dal modello {corsa['modelRows']}, saltate {corsa['skippedRows']}, "
              f"meteo {corsa['weather']}, serving {corsa['serving']}")
        if corsa.get("note"):
            print(f"  note: {corsa['note']}")

    anomalie = chiama(base, chiave, "GET", "/api/v1/kpi/anomalies", {"from": DA, "to": A})
    previsioni = chiama(base, chiave, "GET", "/api/v1/kpi/forecast", {"from": DA, "to": A})["rows"]
    righe = anomalie["rows"]
    confrontate = [p for p in previsioni if p.get("deviationPercent") is not None]
    dal_modello = sum(1 for p in previsioni if p.get("forecastSource") == "modello")

    print(f"\nconfronti: {anomalie['comparedRows']} (laboratorio: {LAB['confronti']})")
    print(f"anomalie oltre {anomalie['thresholdPercent']}%: {len(righe)} "
          f"({100 * len(righe) / max(anomalie['comparedRows'], 1):.0f}%; laboratorio: {LAB['anomalie']}, 26%)")
    print(f"righe dal modello: {dal_modello} su {len(previsioni)}")
    sintesi = {}
    for misura in ("vendite", "ingressi"):
        tutte = [p for p in confrontate if p["measure"] == misura]
        an = [r for r in righe if r["measure"] == misura]
        mediana = statistics.median(abs(float(p["deviationPercent"])) for p in tutte) if tutte else float("nan")
        lab_n, lab_d = LAB[misura]
        print(f"  {misura:<8} anomalie {len(an):>3} su {len(tutte):>3} ({100 * len(an) / max(len(tutte), 1):.0f}%; "
              f"laboratorio {lab_n} su {lab_d}, {100 * lab_n / lab_d:.0f}%); scostamento assoluto mediano {mediana:.1f}%")
        sintesi[misura] = {"anomalie": len(an), "confronti": len(tutte), "mediana_assoluta": round(mediana, 1)}
    per_giorno: dict = {}
    for r in righe:
        per_giorno[r["date"]] = per_giorno.get(r["date"], 0) + 1
    print("  per giorno:", " ".join(f"{g[8:]}:{n}" for g, n in sorted(per_giorno.items())))
    if corsa is not None and corsa["modelRows"] == 0:
        print("\nATTENZIONE: nessuna riga dal modello (serving spento o meteo mancante nell'archivio): "
              "il confronto riguarda ancora il solo riferimento e non dice nulla sul modello.")
    elif corsa is None and dal_modello == 0:
        print("\nATTENZIONE: le previsioni lette non vengono dal modello: ripeti senza --solo-lettura se vuoi la ricostruzione.")

    destinazione = Path(args.uscita)
    destinazione.parent.mkdir(parents=True, exist_ok=True)
    destinazione.write_text(json.dumps({"corsa": corsa, "sintesi": sintesi, "anomalie": anomalie, "righe_dal_modello": dal_modello},
                                       indent=1, ensure_ascii=False), encoding="utf-8")
    print(f"\nrisultati completi: {destinazione}")


if __name__ == "__main__":
    main()
