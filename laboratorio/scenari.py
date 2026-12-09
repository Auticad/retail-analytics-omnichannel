"""Fase 13, giorno 3: scenari estremi nel database di laboratorio.

Il database di laboratorio (retail_analytics_lab) e l'applicazione di laboratorio (porta 8082) sono separati da quelli
di sviluppo: nessuno scenario tocca i dati veri. Vedi la guida fase-13-giorno-3-scenari-estremi.html.

Principio: il simulatore dei negozi dell'applicazione (POST /imports/sample-files) scrive i file "normali" dei giorni
dopo la fine dello storico, con lo stesso modello e la stessa scala. Questo script li modifica secondo lo scenario
(un negozio chiuso, un picco, un calo...), li importa con l'import vero e legge previsioni e anomalie dalle API.

Uso (dalla cartella retail-analytics\\laboratorio, con le variabili RETAIL_API_KEY e MYSQL_PWD impostate):
    python scenari.py elenco
    python scenari.py esegui normale
    python scenari.py esegui chiusura
    python scenari.py riepilogo          # tabella dei risultati gia' salvati
Solo libreria standard di Python.
"""
from __future__ import annotations

import argparse
import json
import os
import random
import shutil
import subprocess
import sys
import urllib.error
import urllib.request
import uuid
from dataclasses import dataclass
from datetime import date, timedelta
from pathlib import Path
from typing import Callable, Optional

ORIGINE = date(2026, 11, 8)                    # ultimo giorno dello storico di laboratorio (domenica)
GIORNI = [ORIGINE + timedelta(days=d) for d in range(1, 9)]   # lunedi 9/11 ... lunedi 16/11
FINESTRA_DA, FINESTRA_A = GIORNI[0], GIORNI[6]  # giorni previsti e confrontati: 9-15/11
GIORNO_DI_CHIUSURA = ORIGINE + timedelta(days=3)    # mercoledi 11/11
GIORNO_DI_PICCO = ORIGINE + timedelta(days=5)       # venerdi 13/11
ULTIMO_GIORNO = GIORNI[7]                       # lunedi 16/11: giorno "di chiusura" della serie, a seme normale
DATABASE_LAB = "retail_analytics_lab"
TIPI = ("vendite", "ingressi")
SOGLIA_EFFETTO_PREDEFINITA = 10.0               # % di variazione tollerata dopo lo scontrino isolato (provvisoria)

# ------------------------------------------------------------------ trasformazioni dei file (funzioni pure)

Righe = list  # righe di dati (senza intestazione), come stringhe


def formato_euro(valore: float) -> str:
    return f"{valore:.2f}".replace(".", ",")


def _scontrini(righe: Righe) -> dict:
    gruppi: dict = {}
    for riga in righe:
        gruppi.setdefault(riga.split(";")[0], []).append(riga)
    return gruppi


def scala_vendite(righe: Righe, fattore: float, seme: int) -> Righe:
    """Fattore < 1: tiene una parte degli scontrini (sempre interi). Fattore intero > 1: ripete gli scontrini
    con numeri nuovi (stessa data, ora, cassa e pagamento)."""
    gruppi = _scontrini(righe)
    numeri = sorted(gruppi, key=int)
    if fattore == 1:
        return list(righe)
    if fattore < 1:
        quanti = round(len(numeri) * fattore)
        scelti = set(random.Random(seme).sample(numeri, quanti))
        return [r for r in righe if r.split(";")[0] in scelti]
    if fattore != int(fattore):
        raise ValueError("Un fattore maggiore di 1 deve essere intero")
    passo = int(max(numeri, key=int))
    out = list(righe)
    for k in range(1, int(fattore)):
        for riga in righe:
            campi = riga.split(";")
            nuovo = int(campi[0]) + k * passo
            if nuovo > 99999:
                raise ValueError("Numero di scontrino oltre 99999: fattore troppo alto per questo file")
            campi[0] = f"{nuovo:05d}"
            out.append(";".join(campi))
    return out


def scala_ingressi(righe: Righe, fattore: float) -> Righe:
    out = []
    for riga in righe:
        ora, ingressi = riga.split(";")
        out.append(f"{ora};{int(int(ingressi) * fattore + 0.5)}")   # arrotondamento per eccesso a .5
    return out


def scontrino_isolato(righe: Righe, importo: float = 20000.0, numero: int = 99999) -> Righe:
    """Un solo scontrino da {importo} euro (una riga, quantita 2): usa EAN, ora e cassa della prima riga del file."""
    prima = righe[0].split(";")
    prezzo = importo / 2
    if prezzo > 10000:
        raise ValueError("Il prezzo massimo dell'import e' 10000,00 e la quantita massima 99")
    riga = ";".join([f"{numero:05d}", "1", prima[2], prima[3], "2", formato_euro(prezzo), "0,00", "CARTA", prima[8]])
    return [riga]


# ------------------------------------------------------------------ scenari

Trasforma = Callable[[str, str, date, Righe], Optional[Righe]]   # (tipo, negozio, giorno, righe) -> righe | None


@dataclass
class Scenario:
    nome: str
    titolo: str
    atteso: str                       # che cosa dice il codice, da confrontare con l'osservato
    trasforma: Trasforma
    calcolo: str = "ricostruzione"    # oppure "operativa"
    origine: date = ORIGINE
    distruttivo: bool = False


def _identita(tipo, negozio, giorno, righe):
    return righe


def _chiusura(negozio_scelto: str) -> Trasforma:
    def f(tipo, negozio, giorno, righe):
        return None if negozio == negozio_scelto and giorno == GIORNO_DI_CHIUSURA else righe
    return f


def _picco(tipo, negozio, giorno, righe):
    if giorno != GIORNO_DI_PICCO:
        return righe
    return scala_vendite(righe, 3, 1) if tipo == "vendite" else scala_ingressi(righe, 3)


def _calo(tipo, negozio, giorno, righe):
    if not (FINESTRA_DA <= giorno <= FINESTRA_A):
        return righe
    seme = int(f"{giorno:%Y%m%d}") + sum(map(ord, negozio))
    return scala_vendite(righe, 0.6, seme) if tipo == "vendite" else scala_ingressi(righe, 0.6)


def _conversione(tipo, negozio, giorno, righe):
    if not (FINESTRA_DA <= giorno <= FINESTRA_A):
        return righe
    seme = int(f"{giorno:%Y%m%d}") + sum(map(ord, negozio))
    return scala_vendite(righe, 0.8, seme) if tipo == "vendite" else scala_ingressi(righe, 1.5)


def _senza_file(negozio_scelto: str) -> Trasforma:
    def f(tipo, negozio, giorno, righe):
        return None if negozio == negozio_scelto and giorno == ULTIMO_GIORNO else righe
    return f


def costruisci_scenari(negozio: str) -> dict:
    lista = [
        Scenario("normale", "Controllo: giorni normali, nessuna modifica",
                 "Pochi scostamenti: serve a misurare il rumore di base prima di leggere gli altri scenari.",
                 _identita),
        Scenario("chiusura", f"Chiusura di {negozio} mercoledi 11/11 (nessun file per quel giorno)",
                 "Vendite e ingressi del negozio a zero: scostamento -100% segnalato come anomalia. "
                 "Gli altri negozi restano normali.", _chiusura(negozio)),
        Scenario("picco", "Picco x3 venerdi 13/11 in tutti i negozi (scontrini e ingressi triplicati)",
                 "Scostamento attorno a +200% in tutti i negozi, vendite e ingressi: segnalato ovunque.", _picco),
        Scenario("calo", "Calo del 40% per una settimana (9-15/11) in tutti i negozi",
                 "Scostamento attorno a -40%, poco oltre la soglia del 35%: alcune righe segnalate e altre no. "
                 "Con la ricostruzione da un'origine piu' tarda si vede quanto il modello si adatta.", _calo),
        Scenario("conversione", "Ingressi +50% e vendite -20% per una settimana (conversione in calo)",
                 "Gli ingressi (+50%) superano la soglia, le vendite (-20%) no: le anomalie sono per misura, "
                 "il calo di conversione non e' una misura e non viene segnalato.", _conversione),
        Scenario("isolato", f"Scontrino isolato da 20.000 euro a {negozio} lunedi 9/11",
                 "Il giorno 9/11 non e' un giorno previsto: si misura quanto cambiano le previsioni dei giorni "
                 "successivi (10-16/11) con e senza lo scontrino nello storico. Soglia provvisoria 10%.",
                 _identita, origine=ORIGINE + timedelta(days=1)),
        Scenario("senza-file", f"Ultimo giorno (16/11) senza i file di {negozio}",
                 "Il giorno e' incompleto: l'origine del calcolo operativo torna al 15/11 e le righe del 16/11 "
                 "non vengono confrontate.", _senza_file(negozio), calcolo="operativa"),
        Scenario("negozio-nuovo", f"{negozio} con sole 3 settimane di storia (DISTRUTTIVO)",
                 "Dal codice: la scala usa 28 giorni consecutivi di storia, quindi con 21 giorni tutte le righe del negozio "
                 "(7 giorni x 2 misure = 14) sono saltate (skippedRows 14); non c'e' un ripiego sul riferimento stagionale.", _identita, distruttivo=True),
    ]
    return {s.nome: s for s in lista}


# ------------------------------------------------------------------ file

def intestazione(tipo: str) -> str:
    return "scontrino;riga;data_ora;ean;quantita;prezzo;sconto;pagamento;cassa" if tipo == "vendite" else "ora;ingressi"


def leggi_file(percorso: Path) -> Righe:
    testo = percorso.read_text(encoding="utf-8-sig")
    return [r for r in testo.splitlines()[1:] if r.strip()]


def scrivi_file(percorso: Path, tipo: str, righe: Righe) -> None:
    percorso.write_text("\r\n".join([intestazione(tipo)] + righe) + "\r\n", encoding="utf-8", newline="")


def nome_file(tipo: str, negozio: str, giorno: date) -> str:
    return f"{tipo}_{negozio}_{giorno:%Y%m%d}.csv"


def trasforma_cartella(inbox: Path, scenario: Scenario) -> dict:
    """Applica lo scenario ai file dei negozi fisici in da-importare. Restituisce un conteggio per il riepilogo."""
    modificati = rimossi = invariati = 0
    for percorso in sorted(inbox.glob("*.csv")):
        parti = percorso.stem.split("_")
        if len(parti) != 3 or parti[0] not in TIPI or parti[1].upper().startswith("WEB"):
            continue
        tipo, negozio, giorno = parti[0], parti[1].upper(), date(int(parti[2][:4]), int(parti[2][4:6]), int(parti[2][6:]))
        righe = leggi_file(percorso)
        nuove = scenario.trasforma(tipo, negozio, giorno, righe)
        if nuove is None:
            percorso.unlink()
            rimossi += 1
        elif nuove == righe:
            invariati += 1
        else:
            scrivi_file(percorso, tipo, nuove)
            modificati += 1
    return {"modificati": modificati, "rimossi": rimossi, "invariati": invariati}


# ------------------------------------------------------------------ rete e database

class Ambiente:
    def __init__(self, args):
        self.base = args.url.rstrip("/")
        self.chiave = os.environ.get("RETAIL_API_KEY")
        if not self.chiave:
            sys.exit("Imposta la chiave tecnica di n8n: $env:RETAIL_API_KEY = Read-Host 'Chiave API n8n' -MaskInput")
        self.cartella_csv = Path(args.cartella_csv).resolve()
        self.risultati = Path(args.risultati).resolve()
        self.contenitore = args.contenitore
        self.database = DATABASE_LAB
        if "lab" not in self.database or "lab" not in str(self.cartella_csv).lower():
            sys.exit("Rifiuto di procedere: database e cartella dei file devono essere quelli di laboratorio")
        self.negozio = args.negozio.upper()
        self.soglia_effetto = args.soglia_effetto

    @property
    def inbox(self) -> Path:
        return self.cartella_csv / "da-importare"

    def chiama(self, metodo: str, percorso: str, parametri: Optional[dict] = None, corpo: Optional[bytes] = None,
               tipo: Optional[str] = None):
        url = self.base + percorso
        if parametri:
            url += "?" + "&".join(f"{k}={v}" for k, v in parametri.items())
        richiesta = urllib.request.Request(url, data=corpo, method=metodo, headers={"X-API-Key": self.chiave})
        if tipo:
            richiesta.add_header("Content-Type", tipo)
        try:
            with urllib.request.urlopen(richiesta, timeout=600) as r:
                testo = r.read().decode("utf-8")
                return json.loads(testo) if testo else None
        except urllib.error.HTTPError as e:
            sys.exit(f"{metodo} {percorso} -> HTTP {e.code}: {e.read().decode('utf-8', 'replace')[:400]}")
        except urllib.error.URLError as e:
            sys.exit(f"{metodo} {percorso} -> non raggiungibile ({e.reason}): l'app di laboratorio e' avviata sulla porta 8082?")

    def carica_file(self, nome: str, contenuto: str):
        confine = uuid.uuid4().hex
        corpo = (f"--{confine}\r\nContent-Disposition: form-data; name=\"files\"; filename=\"{nome}\"\r\n"
                 f"Content-Type: text/csv\r\n\r\n{contenuto}\r\n--{confine}--\r\n").encode("utf-8")
        return self.chiama("POST", "/api/v1/imports", corpo=corpo, tipo=f"multipart/form-data; boundary={confine}")

    def sql(self, testo: str) -> str:
        if not os.environ.get("MYSQL_PWD"):
            sys.exit("Imposta la password MySQL: $env:MYSQL_PWD = Read-Host 'Password MySQL (utente retail)' -MaskInput")
        comando = ["docker", "exec", "-i", "-e", "MYSQL_PWD", self.contenitore, "mysql", "-uretail", "--batch", self.database]
        r = subprocess.run(comando, input=testo, capture_output=True, text=True)
        if r.returncode != 0:
            sys.exit(f"SQL non riuscito: {r.stderr.strip()[:400]}")
        return r.stdout


SQL_RIPRISTINO = """
SET @H = '{origine}';
DELETE FROM forecast;
DELETE FROM forecast_run;
DELETE FROM sale WHERE sale_date > @H;
DELETE FROM sales_transaction WHERE business_date > @H;
DELETE FROM store_traffic WHERE business_date > @H;
DELETE FROM web_funnel_daily WHERE business_date > @H;
DELETE FROM import_rejection;
DELETE FROM import_batch;
"""

SQL_NEGOZIO_NUOVO = """
SET @taglio = DATE_SUB('{origine}', INTERVAL 21 DAY);
SET @n = (SELECT id FROM store WHERE code = '{negozio}');
DELETE FROM sale WHERE store_id = @n AND sale_date < @taglio;
DELETE FROM sales_transaction WHERE store_id = @n AND business_date < @taglio;
DELETE FROM store_traffic WHERE store_id = @n AND business_date < @taglio;
SELECT CONCAT('Negozio {negozio}: righe di vendita rimaste ', COUNT(*)) FROM sale WHERE store_id = @n;
"""


# ------------------------------------------------------------------ esecuzione

def svuota(cartella: Path) -> None:
    if "lab" not in str(cartella).lower():
        sys.exit(f"Rifiuto di svuotare {cartella}: non e' una cartella di laboratorio")
    for p in cartella.glob("*.csv"):
        p.unlink()


def importa_cartella(amb: Ambiente) -> list:
    report = amb.chiama("POST", "/api/v1/imports/inbox")
    stati: dict = {}
    scarti = 0
    for r in report or []:
        stati[r.get("status")] = stati.get(r.get("status"), 0) + 1
        scarti += int(r.get("rowsRejected") or 0)
    print(f"  import: {len(report or [])} file, stati {stati}, righe scartate {scarti}")
    if scarti or set(stati) - {"COMPLETED"}:
        print("  ATTENZIONE: import non pulito (PARTIAL, REJECTED o righe scartate): guarda GET /api/v1/imports "
              "prima di fidarti dei numeri")
    return report or []


def calcola(amb: Ambiente, scenario: Scenario, origine: date) -> dict:
    if scenario.calcolo == "operativa":
        return amb.chiama("POST", "/api/v1/forecast/runs")
    return amb.chiama("POST", "/api/v1/forecast/reconstructions", {"origin": origine.isoformat()})


def leggi_previsioni(amb: Ambiente, da: date, a: date, negozio: Optional[str] = None) -> list:
    p = {"from": da.isoformat(), "to": a.isoformat()}
    if negozio:
        p["store"] = negozio
    return amb.chiama("GET", "/api/v1/kpi/forecast", p)["rows"]


def leggi_anomalie(amb: Ambiente, da: date, a: date) -> dict:
    return amb.chiama("GET", "/api/v1/kpi/anomalies", {"from": da.isoformat(), "to": a.isoformat()})


def riepilogo_anomalie(an: dict, soglia_nome: str = "") -> None:
    righe = an["rows"]
    print(f"  confronti: {an['comparedRows']}  anomalie oltre {an['thresholdPercent']}%: {len(righe)}")
    per_giorno: dict = {}
    for r in righe:
        per_giorno.setdefault((r["date"], r["measure"]), []).append(r)
    for (giorno, misura), gruppo in sorted(per_giorno.items()):
        print(f"    {giorno} {misura:<8} {len(gruppo):>2} negozi, scostamento medio {sum(float(x['deviationPercent']) for x in gruppo) / len(gruppo):+.0f}%")
    for r in righe[:5]:
        print(f"    maggiori: {r['storeCode']} {r['date']} {r['measure']} previsto {r['forecast']} consuntivo {r['actual']} ({r['deviationPercent']}%)")


def esegui(amb: Ambiente, scenario: Scenario, conferma: bool) -> None:
    if scenario.distruttivo and not conferma:
        sys.exit("Lo scenario modifica lo storico del laboratorio in modo non reversibile: ripeti con --distruttivo-ok")
    print(f"== {scenario.nome}: {scenario.titolo}")
    print(f"  atteso dal codice: {scenario.atteso}")
    esito = {"scenario": scenario.nome, "titolo": scenario.titolo, "atteso": scenario.atteso}

    print("  1. ripristino del laboratorio (solo righe dopo l'ultimo giorno di storico)")
    amb.sql(SQL_RIPRISTINO.format(origine=ORIGINE.isoformat()))
    for sotto in ("da-importare", "importati", "scartati"):
        cartella = amb.cartella_csv / sotto
        cartella.mkdir(parents=True, exist_ok=True)
        svuota(cartella)
    if scenario.nome == "negozio-nuovo":
        print("  1b. storico del negozio ridotto a 3 settimane:",
              amb.sql(SQL_NEGOZIO_NUOVO.format(origine=ORIGINE.isoformat(), negozio=amb.negozio)).strip().splitlines()[-1])

    print("  2. file normali dal simulatore dei negozi")
    amb.chiama("POST", "/api/v1/imports/sample-files", {"from": GIORNI[0].isoformat(), "to": GIORNI[-1].isoformat()})

    print("  3. modifica dei file:", trasforma_cartella(amb.inbox, scenario))
    print("  4. import")
    importa_cartella(amb)

    print(f"  5. calcolo {scenario.calcolo} (origine {scenario.origine})")
    corsa0 = calcola(amb, scenario, scenario.origine)
    esito["corsa"] = corsa0
    print(f"     origine {corsa0['originDate']}, righe {corsa0['rows']}, dal modello {corsa0['modelRows']}, "
          f"saltate {corsa0['skippedRows']}, TensorFlow Serving {corsa0['serving']}, meteo {corsa0['weather']}"
          + (f", nota: {corsa0['note']}" if corsa0.get("note") else ""))

    if scenario.nome == "isolato":
        _isolato(amb, scenario, esito)
    else:
        da, a = (FINESTRA_DA, ULTIMO_GIORNO) if scenario.calcolo == "operativa" else (FINESTRA_DA, FINESTRA_A)
        an = leggi_anomalie(amb, da, a)
        esito["anomalie"] = an
        esito["previsioni"] = leggi_previsioni(amb, da, a)
        riepilogo_anomalie(an)
        if scenario.nome == "calo":
            _calo_adattamento(amb, scenario, esito)
        if scenario.nome == "senza-file":
            print(f"  origine del calcolo operativo: {corsa0['originDate']} (atteso {ORIGINE + timedelta(days=7)})")
        if scenario.nome == "negozio-nuovo":
            mie = [r for r in esito["previsioni"] if r["storeCode"] == amb.negozio]
            print(f"  righe di previsione del negozio {amb.negozio}: {len(mie)}; righe saltate nel calcolo: {corsa0['skippedRows']}")

    amb.risultati.mkdir(parents=True, exist_ok=True)
    destinazione = amb.risultati / f"{scenario.nome}.json"
    destinazione.write_text(json.dumps(esito, indent=1, ensure_ascii=False), encoding="utf-8")
    print(f"  risultati completi: {destinazione}")


def _calo_adattamento(amb: Ambiente, scenario: Scenario, esito: dict) -> None:
    origine2 = ORIGINE + timedelta(days=4)    # dopo 4 giorni di calo
    print(f"  6. adattamento: ricostruzione con origine {origine2} (4 giorni di calo gia' nello storico)")
    corsa = amb.chiama("POST", "/api/v1/forecast/reconstructions", {"origin": origine2.isoformat()})
    an = leggi_anomalie(amb, origine2 + timedelta(days=1), FINESTRA_A)
    esito["adattamento"] = {"corsa": corsa, "anomalie": an}
    riepilogo_anomalie(an)
    print("     (se l'adattamento funziona, gli scostamenti dei giorni 13-15/11 sono piu' piccoli di quelli del passo 5)")


def _isolato(amb: Ambiente, scenario: Scenario, esito: dict) -> None:
    da, a = scenario.origine + timedelta(days=1), scenario.origine + timedelta(days=7)
    senza = leggi_previsioni(amb, da, a)
    print(f"  6. scontrino isolato da 20.000 euro a {amb.negozio} il {scenario.origine}")
    # il file originale del giorno non si sovrascrive: si carica un file con il solo scontrino isolato
    originale = amb.cartella_csv / "importati" / nome_file("vendite", amb.negozio, scenario.origine)
    prima_riga = leggi_file(originale)[0]
    contenuto = "\r\n".join([intestazione("vendite")] + scontrino_isolato([prima_riga])) + "\r\n"
    rapporto = amb.carica_file(nome_file("vendite", amb.negozio, scenario.origine), contenuto)
    print("     import:", [(r.get("status"), r.get("rowsLoaded"), r.get("rowsRejected")) for r in rapporto])
    amb.chiama("POST", "/api/v1/forecast/reconstructions", {"origin": scenario.origine.isoformat()})
    con = leggi_previsioni(amb, da, a)
    indice = {(r["storeCode"], r["date"], r["measure"]): float(r["forecast"]) for r in senza}
    peggiore = 0.0
    print(f"  7. variazione delle previsioni dei giorni {da}..{a} con lo scontrino nello storico")
    righe_conf = []
    for r in con:
        prima = indice.get((r["storeCode"], r["date"], r["measure"]))
        if not prima:
            continue
        variazione = (float(r["forecast"]) - prima) / prima * 100
        righe_conf.append({"negozio": r["storeCode"], "giorno": r["date"], "misura": r["measure"],
                           "senza": prima, "con": float(r["forecast"]), "variazione_pct": round(variazione, 1)})
        if r["storeCode"] == amb.negozio and r["measure"] == "vendite":
            print(f"     {r['date']} {amb.negozio} vendite: {prima:,.0f} -> {float(r['forecast']):,.0f} ({variazione:+.1f}%)")
        peggiore = max(peggiore, abs(variazione))
    esito["confronto"] = righe_conf
    altri = [x for x in righe_conf if x["negozio"] != amb.negozio]
    peggiore_altri = max((abs(x["variazione_pct"]) for x in altri), default=0.0)
    print(f"     variazione massima assoluta: {peggiore:.1f}%  (negozi diversi dal {amb.negozio}: {peggiore_altri:.1f}%)")
    print(f"     criterio provvisorio {amb.soglia_effetto:.0f}%: {'RISPETTATO' if peggiore <= amb.soglia_effetto else 'NON RISPETTATO: da documentare come limite'}")


def riepilogo(cartella: Path) -> None:
    """Tabella riassuntiva dei risultati salvati (uno scenario per riga), da incollare nella guida."""
    print("| scenario | origine | righe | dal modello | saltate | confronti | anomalie | scostamento max |")
    print("|---|---|---|---|---|---|---|---|")
    for percorso in sorted(cartella.glob("*.json")):
        e = json.loads(percorso.read_text(encoding="utf-8"))
        corsa, an = e.get("corsa", {}), e.get("anomalie", {})
        righe = an.get("rows", [])
        massimo = max((abs(float(r["deviationPercent"])) for r in righe), default=0.0)
        confronto = e.get("confronto")
        if confronto:    # scenario "isolato": non ha anomalie, ha il confronto fra due calcoli
            massimo = max((abs(x["variazione_pct"]) for x in confronto), default=0.0)
        print(f"| {e['scenario']} | {corsa.get('originDate', '')} | {corsa.get('rows', '')} | {corsa.get('modelRows', '')} "
              f"| {corsa.get('skippedRows', '')} | {an.get('comparedRows', '')} | {len(righe) if an else ''} | {massimo:.1f}% |")


def main(argv=None) -> None:
    radice = Path(__file__).resolve().parents[2]       # ...\spring-boot-retail-analytics
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("comando", choices=["elenco", "esegui", "riepilogo"])
    p.add_argument("scenario", nargs="?")
    p.add_argument("--url", default="http://localhost:8082")
    p.add_argument("--cartella-csv", default=str(radice / "dati" / "lab" / "csv"))
    p.add_argument("--risultati", default=str(radice / "dati" / "lab" / "risultati"))
    p.add_argument("--contenitore", default="mysql_9")
    p.add_argument("--negozio", default="MI01")
    p.add_argument("--soglia-effetto", type=float, default=SOGLIA_EFFETTO_PREDEFINITA)
    p.add_argument("--distruttivo-ok", action="store_true")
    args = p.parse_args(argv)
    scenari = costruisci_scenari(args.negozio.upper())
    if args.comando == "riepilogo":
        riepilogo(Path(args.risultati))
        return
    if args.comando == "elenco":
        for s in scenari.values():
            print(f"{s.nome:<14} {s.titolo}{'  [distruttivo]' if s.distruttivo else ''}")
        return
    if args.scenario not in scenari:
        sys.exit(f"Scenario sconosciuto: scegli fra {', '.join(scenari)}")
    esegui(Ambiente(args), scenari[args.scenario], args.distruttivo_ok)


if __name__ == "__main__":
    main()
