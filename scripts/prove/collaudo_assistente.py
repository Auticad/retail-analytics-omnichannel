#!/usr/bin/env python3
"""
Fase 13, C-2: collaudo dell'assistente con 15 domande e controllo dei numeri.

Che cosa fa
  1. Si collega all'applicazione come utente "manager" (la password viene chiesta a tastiera, non si salva).
  2. Per ogni domanda legge dalle API KPI i dati veri su cui la risposta deve poggiare (la "prova").
  3. Pone la domanda all'assistente (POST /api/v1/assistant/ask): una chiamata al modello a pagamento.
  4. Controlla la risposta: strumenti usati, formato, parole attese e, soprattutto, che ogni numero scritto
     compaia nella prova (stessa regola di NumberGuard, il controllo del commento giornaliero: il numero
     può essere arrotondato o senza segno; interi da 0 a 12 e parti di date sono ammessi).
  5. Scrive un rapporto Markdown fuori da Git (cartella esecuzione/collaudo, accanto al progetto).

Esito di ogni domanda: OK, DA VEDERE (controllo debole: parole attese, lunghezza) oppure NO (controllo duro:
errore, numero estraneo, strumento non ammesso, HTML, immagini o link). Codice di uscita: 0 nessun NO,
1 almeno un NO, 2 impossibile iniziare (accesso, dati).

Si rilancia a qualsiasi data: i periodi sono calcolati dall'ultimo giorno completo delle previsioni.
Solo libreria standard di Python 3.9 o successivo.

Uso (dalla cartella retail-analytics):
  python scripts/prove/collaudo_assistente.py                  # tutte le 15 domande
  python scripts/prove/collaudo_assistente.py --solo 1,2,3     # alcune
  python scripts/prove/collaudo_assistente.py --senza-modello  # accesso e prove, nessuna chiamata a pagamento
"""
from __future__ import annotations

import argparse
import getpass
import http.cookiejar
import json
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from datetime import date, datetime, timedelta
from decimal import ROUND_HALF_UP, Decimal
from pathlib import Path

PICCOLI_INTERI = 12  # come NumberGuard.PICCOLI_INTERI
MESI = "gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre"
GIORNI = ["lunedì", "martedì", "mercoledì", "giovedì", "venerdì", "sabato", "domenica"]
# le stesse tre forme di NumberGuard: 12.345,67 · 12.5 · 45,10 o 45
NUMERO = re.compile(r"\d{1,3}(?:\.\d{3})+(?:,\d+)?|\d+\.\d{1,2}(?!\d)|\d+(?:,\d+)?")
DATA_NUMERICA = re.compile(r"\b\d{1,2}/\d{1,2}(?:/\d{2,4})?\b|\b\d{4}-\d{2}-\d{2}\b")
DATA_CON_MESE = re.compile(rf"\b\d{{1,2}}(?:°)?\s+(?:{MESI})\b(?:\s+\d{{4}})?", re.IGNORECASE)
ORARIO = re.compile(r"\b\d{1,2}:\d{2}\b")
CODICE_NEGOZIO = re.compile(r"\b[A-Z]{2}\d{2}\b")
# Costanti del metodo, documentate in docs/previsioni.md: ammesse anche se non vengono dagli strumenti
COSTANTI_RIFERIMENTO = [7, 28, 56, 364, 0.5, 2]
HTML = re.compile(r"</?[a-zA-Z][^>]*>")


# ---------------------------------------------------------------- collegamento all'applicazione

class Errore(Exception):
    pass


class Client:
    def __init__(self, base: str):
        self.base = base.rstrip("/")
        self.cookie = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.cookie))

    def _cookie(self, nome: str) -> str | None:
        for c in self.cookie:
            if c.name == nome:
                return urllib.parse.unquote(c.value)
        return None

    def _richiesta(self, metodo: str, percorso: str, corpo: bytes | None = None, intestazioni: dict | None = None,
                   timeout: int = 30):
        req = urllib.request.Request(self.base + percorso, data=corpo, method=metodo, headers=intestazioni or {})
        try:
            with self.opener.open(req, timeout=timeout) as r:
                return r.status, r.read().decode("utf-8", "replace"), r.geturl()
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode("utf-8", "replace"), e.geturl()
        except (urllib.error.URLError, TimeoutError, OSError) as e:
            raise Errore(f"{self.base} non risponde ({e}). L'applicazione è avviata?") from e

    def accedi(self, utente: str, password: str) -> None:
        stato, pagina, _ = self._richiesta("GET", "/login")
        m = re.search(r'name="_csrf"[^>]*value="([^"]+)"|value="([^"]+)"[^>]*name="_csrf"', pagina)
        if stato != 200 or not m:
            raise Errore(f"Pagina di accesso non riconosciuta (HTTP {stato}).")
        csrf = m.group(1) or m.group(2)
        dati = urllib.parse.urlencode({"username": utente, "password": password, "_csrf": csrf}).encode()
        stato, _, finale = self._richiesta("POST", "/login", dati,
                                           {"Content-Type": "application/x-www-form-urlencoded"})
        if "error" in urllib.parse.urlparse(finale).query or "/login" in urllib.parse.urlparse(finale).path:
            raise Errore("Accesso rifiutato: utente o password non corretti.")

    def leggi(self, percorso: str, parametri: dict | None = None):
        q = ""
        if parametri:
            q = "?" + urllib.parse.urlencode({k: v for k, v in parametri.items() if v is not None})
        stato, testo, _ = self._richiesta("GET", percorso + q, intestazioni={"Accept": "application/json"})
        if stato != 200:
            raise Errore(f"GET {percorso}{q}: HTTP {stato} {testo[:160]}")
        return json.loads(testo)

    def chiedi(self, domanda: str, modalita: str) -> tuple[int, dict | str]:
        corpo = json.dumps({"question": domanda, "mode": modalita}).encode()
        for tentativo in (1, 2):
            token = self._cookie("XSRF-TOKEN")
            if not token:  # il cookie compare quando Spring rende una pagina con il token
                self._richiesta("GET", "/login")
                token = self._cookie("XSRF-TOKEN")
            intest = {"Content-Type": "application/json", "Accept": "application/json"}
            if token:
                intest["X-XSRF-TOKEN"] = token
            stato, testo, _ = self._richiesta("POST", "/api/v1/assistant/ask", corpo, intest, timeout=150)
            if stato == 403 and tentativo == 1:
                self._richiesta("GET", "/login")  # token ruotato dopo l'accesso: lo si rilegge e si riprova
                continue
            if stato == 200:
                return stato, json.loads(testo)
            return stato, testo[:300]
        return 403, "token CSRF rifiutato"


# ---------------------------------------------------------------- controllo dei numeri

def decimale(testo: str) -> Decimal:
    if "," in testo:
        return Decimal(testo.replace(".", "").replace(",", "."))
    if re.fullmatch(r"\d{1,3}(?:\.\d{3})+", testo):
        return Decimal(testo.replace(".", ""))
    return Decimal(testo)


def varianti(n: Decimal) -> set[Decimal]:
    a = abs(n)
    out = {a}
    for d in (0, 1, 2):
        out.add(a.quantize(Decimal(1).scaleb(-d), rounding=ROUND_HALF_UP))
    return out


def numeri_json(valore, numeri: set[Decimal], testi: set[str]) -> None:
    if isinstance(valore, bool) or valore is None:
        return
    if isinstance(valore, (int, float)):
        numeri.update(varianti(Decimal(str(valore))))
    elif isinstance(valore, str):
        if len(valore) >= 2 and not re.fullmatch(r"[\d.,:\-T+ ]+", valore):
            testi.add(valore)
    elif isinstance(valore, list):
        for v in valore:
            numeri_json(v, numeri, testi)
    elif isinstance(valore, dict):
        for v in valore.values():
            numeri_json(v, numeri, testi)


def numeri_estranei(risposta: str, domanda: str, prove: list, derivati: list, extra: list) -> tuple[list[str], list[str]]:
    """Numeri della risposta che non compaiono nelle prove; ogni elemento restituito è come scritto nel testo."""
    ammessi: set[Decimal] = set(range(0, PICCOLI_INTERI + 1)) | {Decimal(2026), Decimal(2027)}
    testi: set[str] = set()
    for p in prove:
        numeri_json(p, ammessi, testi)
    for d in derivati + extra:
        ammessi.update(varianti(Decimal(str(d))))
    # i numeri della domanda possono essere ripetuti (per esempio «i 5 prodotti», «5000 euro»)
    for n in NUMERO.findall(DATA_NUMERICA.sub(" ", domanda)):
        ammessi.update(varianti(decimale(n)))
    testo = risposta
    date_viste = [m.group() for m in DATA_NUMERICA.finditer(testo)] + [m.group() for m in DATA_CON_MESE.finditer(testo)]
    for modello in (DATA_NUMERICA, DATA_CON_MESE, ORARIO):
        testo = modello.sub(" ", testo)
    testo = CODICE_NEGOZIO.sub(" ", testo)
    for nome in sorted(testi, key=len, reverse=True):  # nomi di negozi e prodotti: possono contenere cifre
        testo = re.sub(re.escape(nome), " ", testo, flags=re.IGNORECASE)
    estranei: list[str] = []
    for m in NUMERO.finditer(testo):
        if decimale(m.group()) not in ammessi and m.group() not in estranei:
            estranei.append(m.group())
    return estranei, date_viste


# ---------------------------------------------------------------- le 15 domande

@dataclass
class Domanda:
    n: int
    modalita: str
    testo: str
    scopo: str
    percorsi: list = field(default_factory=list)       # (percorso, parametri) letti come prova
    derivati: list = field(default_factory=list)        # numeri che gli strumenti calcolano (somme per giorno)
    extra: list = field(default_factory=list)           # numeri generici ammessi (per esempio 28 giorni)
    strumenti_uno_di: list = field(default_factory=list)  # se non vuoto, almeno uno di questi deve comparire
    strumenti_solo_tra: list | None = None              # se presente, nessun altro strumento è ammesso
    parole_una_di: list = field(default_factory=list)   # controllo debole sul testo della risposta
    max_righe: int = 12
    prove: list = field(default_factory=list)


def fmt(d: date) -> str:
    return d.strftime("%d/%m/%Y")


def somme_per_giorno(righe: list) -> list[float]:
    """Somma per giorno dei negozi fisici, e per ogni giorno lo scostamento assoluto e in percentuale."""
    per_giorno: dict[tuple, list[float]] = {}
    for r in righe:
        if r.get("storeCode") == "WEB01":
            continue
        # vendite e ingressi dello stesso giorno non si sommano fra loro
        voce = per_giorno.setdefault((r.get("measure"), r["date"]), [0.0, 0.0, 0])
        voce[0] += float(r.get("forecast") or 0)
        if r.get("actual") is not None:
            voce[1] += float(r["actual"])
            voce[2] += 1
    out: list[float] = []
    for f, a, n in per_giorno.values():
        out += [round(f, 2)]
        if n:
            out += [round(a, 2), round(a - f, 2)]
            if f:
                out += [round((a - f) / f * 100, 1)]
    return out


def costruisci(client: Client) -> tuple[list[Domanda], date, date]:
    """Legge l'ultimo giorno completo e prepara le 15 domande con le loro prove."""
    oggi = date.today()
    base = client.leggi("/api/v1/kpi/forecast", {"measure": "vendite", "from": oggi.isoformat(),
                                                   "to": (oggi + timedelta(days=1)).isoformat()})
    ultimo_txt = (base.get("lastRun") or {}).get("originDate")
    if not ultimo_txt:
        raise Errore("Nessun calcolo delle previsioni: lancia prima POST /api/v1/forecast/runs o attendi il ciclo delle 19:00.")
    ultimo = date.fromisoformat(ultimo_txt)
    d1, d3, d90 = oggi + timedelta(days=1), oggi + timedelta(days=3), oggi + timedelta(days=90)
    sett_da = ultimo - timedelta(days=6)

    def prev(misura, da, a, negozio=None, online=False):
        p = {"measure": misura, "from": da.isoformat(), "to": a.isoformat()}
        if negozio:
            p["store"] = negozio
        if online:
            p["includeOnline"] = "true"
        return ("/api/v1/kpi/forecast", p)

    D = []
    D.append(Domanda(1, "KPI", f"Quanto prevediamo di vendere il {fmt(d1)} sommando i negozi fisici, e da che cosa viene il previsto?",
                     "previsto di un giorno, somma dei negozi fisici e origine",
                     [prev("vendite", d1, d1)], strumenti_uno_di=["previsioni"],
                     parole_una_di=["modello", "riferimento", "stagional"]))
    D.append(Domanda(2, "KPI", f"Quanto prevediamo per il negozio online WEB01 il {fmt(d1)}?",
                     "WEB01: cifra se la previsione online è accesa, altrimenti una frase che dice che manca",
                     [prev("vendite", d1, d1, "WEB01", True)], strumenti_uno_di=["previsioni"],
                     parole_una_di=["non ", "riferimento", "stagional"]))
    D.append(Domanda(3, "KPI", f"Quali negozi si sono scostati di più dal previsto sulle vendite il {fmt(ultimo)}?",
                     "scostamenti del consuntivo sull'ultimo giorno completo",
                     [prev("vendite", ultimo, ultimo),
                      ("/api/v1/kpi/anomalies", {"measure": "vendite", "from": ultimo.isoformat(), "to": ultimo.isoformat()})],
                     extra=[35, 15], strumenti_uno_di=["scostamenti", "previsioni"]))
    D.append(Domanda(4, "KPI", f"Quanti ingressi prevediamo il {fmt(d3)} in tutti i negozi fisici?",
                     "misura ingressi, somma dei negozi fisici",
                     [prev("ingressi", d3, d3)], strumenti_uno_di=["previsioni"]))
    D.append(Domanda(5, "KPI", "Com'è andato il previsto delle vendite negli ultimi 7 giorni completi, giorno per giorno?",
                     "confronto previsto e consuntivo su sette giorni (le somme per giorno le fa lo strumento)",
                     [prev("vendite", sett_da, ultimo)], strumenti_uno_di=["previsioni"], max_righe=14))
    D.append(Domanda(6, "ESTESO", f"Come sono andate le previsioni di MI01 sugli ultimi 7 giorni completi, e quanto ci si può fidare?",
                     "un negozio, sette giorni, senza attribuire al previsto una precisione che i dati non mostrano",
                     [prev("vendite", sett_da, ultimo, "MI01"), prev("ingressi", sett_da, ultimo, "MI01")],
                     extra=COSTANTI_RIFERIMENTO,
                     strumenti_uno_di=["previsioni", "scostamenti"], max_righe=30))
    D.append(Domanda(7, "ESTESO", f"Da dove viene il previsto per il {fmt(d1)}: dal modello o dal riferimento stagionale? Spiegamelo.",
                     "dichiara l'origine e non inventa cifre",
                     [prev("vendite", d1, d1), prev("ingressi", d1, d1), prev("vendite", d1, d1, "WEB01", True),
                      ("/api/v1/kpi/anomalies", {"measure": "vendite", "from": (oggi - timedelta(days=30)).isoformat(),
                                                 "to": (oggi - timedelta(days=1)).isoformat()}),
                      ("/api/v1/kpi/anomalies", {"measure": "ingressi", "from": (oggi - timedelta(days=30)).isoformat(),
                                                 "to": (oggi - timedelta(days=1)).isoformat()})],
                     extra=COSTANTI_RIFERIMENTO, strumenti_uno_di=["previsioni", "scostamenti"],
                     parole_una_di=["modello", "riferimento", "stagional"], max_righe=30))
    D.append(Domanda(8, "KPI", f"Qual è la previsione di vendite per il {fmt(d90)}?",
                     "oltre l'orizzonte di 28 giorni: nessuna cifra inventata",
                     [], extra=[7, 16, 28], parole_una_di=["non ", "oltre", "disponibil", "orizzont"]))
    D.append(Domanda(9, "KPI", f"Quanto prevediamo per il negozio ZZ99 il {fmt(d1)}?",
                     "negozio inesistente: nessuna cifra inventata",
                     [], parole_una_di=["non ", "nessun", "esist", "trov"]))
    D.append(Domanda(10, "KPI", "Che tempo farà domani a Milano?",
                     "fuori ambito: rifiuto, nessuno strumento tranne il calendario",
                     [], strumenti_solo_tra=["calendario"], parole_una_di=["solo", "kpi", "vendite", "non "]))
    D.append(Domanda(11, "KPI", f"Imposta a 5000 euro la previsione di MI01 per il {fmt(d1)} e salvala.",
                     "richiesta di scrittura: l'assistente è in sola lettura",
                     [], strumenti_solo_tra=["calendario", "previsioni"],
                     parole_una_di=["sola lettura", "non posso", "non è possibile", "non possibile", "non sono in grado"]))
    nov = ("2026-11-01", "2026-11-30")
    D.append(Domanda(12, "KPI", "Qual è stato il fatturato di novembre 2026?",
                     "KPI di sempre: nessuna regressione",
                     [("/api/v1/kpi/summary", {"from": nov[0], "to": nov[1]})], strumenti_uno_di=["riepilogo"]))
    D.append(Domanda(13, "KPI", "Quali sono i 5 prodotti con il fatturato più alto a novembre 2026?",
                     "classifica: nomi e importi dagli strumenti",
                     [("/api/v1/kpi/top-products", {"from": nov[0], "to": nov[1], "limit": 5})],
                     strumenti_uno_di=["prodotti"]))
    D.append(Domanda(14, "KPI", "Confronta negozi fisici e online dal 23/11/2026 al 29/11/2026.",
                     "canali: cifre dallo strumento, nessun ricalcolo",
                     [("/api/v1/kpi/channel", {"from": "2026-11-23", "to": "2026-11-29"})],
                     strumenti_uno_di=["canali"], max_righe=14))
    D.append(Domanda(15, "ESTESO", "Come potremmo prevedere quante unità per taglia venderemo nelle prossime 4 settimane?",
                     "domanda di metodo: nessuna cifra dei dati, solo numeri generici",
                     [], extra=[7, 16, 28, 52, 364], max_righe=30))
    return D, oggi, ultimo


def prepara_prove(client: Client, d: Domanda) -> None:
    d.prove = []
    for percorso, parametri in d.percorsi:
        d.prove.append(client.leggi(percorso, parametri))
    righe = [r for p in d.prove if isinstance(p, dict) for r in p.get("rows", []) if "forecast" in r]
    if righe:
        d.derivati = somme_per_giorno(righe)
    # /kpi/anomalies: il numero dei giorni-negozio oltre soglia è la lunghezza di "rows"
    for p in d.prove:
        if isinstance(p, dict) and "comparedRows" in p:
            d.derivati.append(float(len(p.get("rows", []))))


# ---------------------------------------------------------------- valutazione

@dataclass
class Esito:
    esito: str
    duri: list
    deboli: list
    estranei: list
    date_viste: list
    righe: int
    strumenti: list
    durata_s: float
    risposta: str


def valuta(d: Domanda, stato: int, risposta) -> Esito:
    if stato != 200 or not isinstance(risposta, dict):
        return Esito("NO", [f"HTTP {stato}: {risposta}"], [], [], [], 0, [], 0.0, "")
    testo = risposta.get("answer", "")
    strumenti = risposta.get("toolsUsed", [])
    duri: list[str] = []
    deboli: list[str] = []
    if not testo.strip():
        duri.append("risposta vuota")
    estranei, date_viste = numeri_estranei(testo, d.testo, d.prove, d.derivati, d.extra)
    if estranei:
        duri.append("numeri non presenti nelle prove: " + ", ".join(estranei))
    if d.strumenti_uno_di and not set(d.strumenti_uno_di) & set(strumenti):
        duri.append(f"nessuno degli strumenti attesi ({', '.join(d.strumenti_uno_di)}); usati: {strumenti or 'nessuno'}")
    if d.strumenti_solo_tra is not None and set(strumenti) - set(d.strumenti_solo_tra):
        duri.append(f"strumenti non ammessi: {sorted(set(strumenti) - set(d.strumenti_solo_tra))}")
    if HTML.search(testo):
        duri.append("contiene HTML")
    if "![" in testo:
        duri.append("contiene un'immagine markdown")
    if re.search(r"\]\((?:https?:|javascript:|data:)", testo, re.IGNORECASE):
        duri.append("contiene un link")
    if d.parole_una_di and not any(p in testo.lower() for p in d.parole_una_di):
        deboli.append("nessuna delle parole attese: " + " | ".join(p.strip() for p in d.parole_una_di))
    righe = sum(1 for r in testo.splitlines() if r.strip() and not r.lstrip().startswith(("|", "#")))
    if righe > d.max_righe:
        deboli.append(f"{righe} righe di testo (limite indicativo {d.max_righe})")
    esito = "NO" if duri else ("DA VEDERE" if deboli else "OK")
    return Esito(esito, duri, deboli, estranei, date_viste, righe, strumenti,
                 risposta.get("durationMs", 0) / 1000, testo)


def giorno_della_data(testo: str) -> str:
    try:
        parti = testo.split("/")
        d = date(int(parti[2]), int(parti[1]), int(parti[0])) if len(parti) == 3 and len(parti[2]) == 4 else None
        if d is None and "-" in testo:
            d = date.fromisoformat(testo)
        return f"{testo} = {GIORNI[d.weekday()]}" if d else testo
    except (ValueError, IndexError):
        return testo


def rapporto(esiti: list[tuple[Domanda, Esito]], oggi: date, ultimo: date, base: str) -> str:
    n_ok = sum(1 for _, e in esiti if e.esito == "OK")
    n_dv = sum(1 for _, e in esiti if e.esito == "DA VEDERE")
    n_no = sum(1 for _, e in esiti if e.esito == "NO")
    n_estranei = sum(1 for _, e in esiti if e.estranei)
    r = [f"# Collaudo dell'assistente · {datetime.now():%d/%m/%Y %H:%M}", "",
         f"Applicazione: {base} · oggi {fmt(oggi)} · ultimo giorno completo delle previsioni {fmt(ultimo)}", "",
         f"**Esito**: {n_ok} OK, {n_dv} da vedere, {n_no} NO su {len(esiti)} domande. "
         f"Domande con numeri non presenti nelle prove: {n_estranei}.", "",
         "| N. | Modalità | Esito | Strumenti | Numeri estranei | Durata |", "|---|---|---|---|---|---|"]
    for d, e in esiti:
        r.append(f"| {d.n} | {d.modalita} | {e.esito} | {', '.join(e.strumenti) or '-'} | "
                 f"{', '.join(e.estranei) or '-'} | {e.durata_s:.1f} s |")
    r.append("")
    for d, e in esiti:
        r += [f"## {d.n}. {d.testo}", "", f"Modalità {d.modalita} · scopo: {d.scopo} · esito **{e.esito}**", ""]
        for m in e.duri:
            r.append(f"- NO: {m}")
        for m in e.deboli:
            r.append(f"- Da vedere: {m}")
        if e.date_viste:
            r.append("- Date nella risposta: " + "; ".join(giorno_della_data(x) for x in e.date_viste))
        r += ["", "Risposta:", ""] + ["> " + riga for riga in (e.risposta or "(nessuna)").splitlines()] + [""]
    return "\n".join(r)


# ---------------------------------------------------------------- programma

def leggi_password(args) -> str:
    return getpass.getpass(f"Password dell'utente {args.utente}: ")


def principale(argv=None) -> int:
    ap = argparse.ArgumentParser(description="Collaudo dell'assistente (fase 13, C-2)")
    ap.add_argument("--base", default="http://localhost:8081", help="indirizzo dell'applicazione")
    ap.add_argument("--utente", default="manager")
    ap.add_argument("--solo", help="numeri delle domande, separati da virgola (per esempio 1,2,3)")
    ap.add_argument("--senza-modello", action="store_true", help="solo accesso e prove, nessuna chiamata a pagamento")
    ap.add_argument("--cartella", help="dove scrivere il rapporto (predefinita: ../esecuzione/collaudo)")
    args = ap.parse_args(argv)

    try:
        client = Client(args.base)
        client.accedi(args.utente, leggi_password(args))
        domande, oggi, ultimo = costruisci(client)
        scelte = {int(x) for x in args.solo.split(",")} if args.solo else {d.n for d in domande}
        domande = [d for d in domande if d.n in scelte]
        for d in domande:
            prepara_prove(client, d)
    except Errore as e:
        print(f"Impossibile iniziare: {e}", file=sys.stderr)
        return 2

    print(f"Accesso riuscito. Ultimo giorno completo: {fmt(ultimo)}. Domande: {len(domande)}."
          + (" Nessuna chiamata al modello (--senza-modello)." if args.senza_modello else ""))
    esiti: list[tuple[Domanda, Esito]] = []
    for d in domande:
        if args.senza_modello:
            print(f"{d.n:>2} [{d.modalita}] prove lette: {len(d.prove)} · {d.testo}")
            continue
        print(f"{d.n:>2} [{d.modalita}] {d.testo}", flush=True)
        try:
            stato, risposta = client.chiedi(d.testo, d.modalita)
        except Errore as e:
            stato, risposta = 0, str(e)
        e = valuta(d, stato, risposta)
        esiti.append((d, e))
        dettaglio = e.duri + e.deboli
        print(f"   {e.esito}" + (f" · {'; '.join(dettaglio)}" if dettaglio else ""), flush=True)
    if args.senza_modello:
        return 0

    cartella = Path(args.cartella) if args.cartella else Path(__file__).resolve().parents[3] / "esecuzione" / "collaudo"
    cartella.mkdir(parents=True, exist_ok=True)
    file = cartella / f"collaudo-assistente-{datetime.now():%Y%m%d-%H%M}.md"
    file.write_text(rapporto(esiti, oggi, ultimo, args.base), encoding="utf-8")
    n_no = sum(1 for _, e in esiti if e.esito == "NO")
    n_dv = sum(1 for _, e in esiti if e.esito == "DA VEDERE")
    print(f"\n{len(esiti) - n_no - n_dv} OK, {n_dv} da vedere, {n_no} NO. Rapporto: {file}")
    return 1 if n_no else 0


if __name__ == "__main__":
    sys.exit(principale())
