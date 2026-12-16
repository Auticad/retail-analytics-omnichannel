"""Controlla che il diagramma ER nei documenti sia allineato alle migrazioni Flyway.

Confronta lo schema ricavato da src/main/resources/db/migration (tabelle e chiavi esterne dichiarate) con:
  - docs/diagramma-er.md              (diagrammi Mermaid e frasi con i totali);
  - docs/diagramma-er-progetto.html   (figura panoramica e frasi con i totali).
Le relazioni logiche (senza vincolo nel database) non stanno nelle migrazioni: si controlla solo che le due
pagine disegnino le stesse e che nessuna coincida con una chiave esterna.

Uso:   python scripts/prove/verifica_er.py
       python scripts/prove/verifica_er.py --html guide/diagramma-er-progetto.html   altra copia dell'HTML
Esito: 0 = allineato; 1 = divergenze (elencate); 2 = il controllo non e' affidabile (istruzione SQL non gestita
       o file mancante): verifica a mano.
Non legge il database e non scrive nulla. Solo libreria standard.
Limite: non controlla colonne, tipi, viste, colori dei domini ne' i testi descrittivi: solo tabelle, chiavi
esterne, relazioni logiche e i totali scritti nelle frasi. Una tabella nuova va comunque classificata a mano.
"""
import html
import re
import sys
from pathlib import Path

RADICE = Path(__file__).resolve().parents[2]
MIGRAZIONI = RADICE / "src" / "main" / "resources" / "db" / "migration"
DOC_MD = RADICE / "docs" / "diagramma-er.md"
DOC_HTML = RADICE / "docs" / "diagramma-er-progetto.html"


class NonGestito(Exception):
    pass


def pulisci(sql: str) -> str:
    sql = re.sub(r"/\*.*?\*/", "", sql, flags=re.S)
    return re.sub(r"--[^\n]*", "", sql)


def corpo_tra_parentesi(testo: str, inizio: int) -> tuple:
    """Dato l'indice della '(' di apertura, restituisce (contenuto, indice dopo la ')')."""
    profondita = 0
    for i in range(inizio, len(testo)):
        if testo[i] == "(":
            profondita += 1
        elif testo[i] == ")":
            profondita -= 1
            if profondita == 0:
                return testo[inizio + 1:i], i + 1
    raise NonGestito("parentesi non chiusa in un CREATE TABLE")


def voci_di_primo_livello(corpo: str) -> list:
    voci, livello, corrente = [], 0, []
    for c in corpo:
        if c == "(":
            livello += 1
        elif c == ")":
            livello -= 1
        if c == "," and livello == 0:
            voci.append("".join(corrente).strip())
            corrente = []
        else:
            corrente.append(c)
    if "".join(corrente).strip():
        voci.append("".join(corrente).strip())
    return voci


RE_FK = re.compile(
    r"(?:CONSTRAINT\s+`?(\w+)`?\s+)?FOREIGN\s+KEY\s*\(([^)]*)\)\s*REFERENCES\s+`?(\w+)`?", re.I)


def schema_da_migrazioni() -> tuple:
    """Restituisce (tabelle, fk, ultima_versione): fk e' una lista di (figlia, genitrice, nome_vincolo)."""
    if not MIGRAZIONI.is_dir():
        raise NonGestito(f"cartella delle migrazioni non trovata: {MIGRAZIONI}")

    def chiave(p: Path):
        m = re.match(r"V(\d+)__", p.name)
        return (0, int(m.group(1))) if m else (1, 0)

    file_sql = sorted(MIGRAZIONI.glob("*.sql"), key=chiave)
    tabelle, fk, ultima = set(), [], 0
    for f in file_sql:
        m = re.match(r"V(\d+)__", f.name)
        if m:
            ultima = max(ultima, int(m.group(1)))
        sql = pulisci(f.read_text(encoding="utf-8"))
        if re.search(r"\bRENAME\s+(TABLE|TO)\b", sql, re.I):
            raise NonGestito(f"{f.name}: RENAME non gestito dallo script")
        for m in re.finditer(r"CREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?`?(\w+)`?\s*\(", sql, re.I):
            nome = m.group(1)
            corpo, _ = corpo_tra_parentesi(sql, m.end() - 1)
            tabelle.add(nome)
            for voce in voci_di_primo_livello(corpo):
                mf = RE_FK.search(voce)
                if mf and voce.upper().lstrip().startswith(("CONSTRAINT", "FOREIGN")):
                    fk.append((nome, mf.group(3), mf.group(1) or ""))
        for m in re.finditer(r"ALTER\s+TABLE\s+`?(\w+)`?\s+(.*?);", sql, re.S | re.I):
            nome, resto = m.group(1), m.group(2)
            if nome not in tabelle:
                continue
            for voce in voci_di_primo_livello(resto):
                v = voce.strip()
                mf = RE_FK.search(v)
                if re.match(r"ADD\b", v, re.I) and mf:
                    fk.append((nome, mf.group(3), mf.group(1) or ""))
                md = re.match(r"DROP\s+(?:FOREIGN\s+KEY|CONSTRAINT)\s+`?(\w+)`?", v, re.I)
                if md:
                    prima = len(fk)
                    fk = [x for x in fk if not (x[0] == nome and x[2] == md.group(1))]
                    if len(fk) == prima:
                        raise NonGestito(f"{f.name}: DROP di un vincolo non riconosciuto ({md.group(1)})")
        for m in re.finditer(r"DROP\s+TABLE\s+(?:IF\s+EXISTS\s+)?`?(\w+)`?", sql, re.I):
            if m.group(1) in tabelle:
                tabelle.discard(m.group(1))
                fk = [x for x in fk if m.group(1) not in (x[0], x[1])]
    return tabelle, fk, ultima


RE_REL = re.compile(r"^\s*(\w+)\s+[|o}{]{2}(--|\.\.)[|o}{]{2}\s+(\w+)\s*:", re.M)


def da_mermaid(testo: str) -> tuple:
    """(tabelle, coppie continue (figlia, genitrice), coppie tratteggiate)."""
    tabelle, continue_, tratteggiate = set(), set(), set()
    for blocco in re.findall(r"```mermaid\n(.*?)```", testo, re.S):
        tabelle.update(re.findall(r"^\s+(\w+)\s*\{\s*$", blocco, re.M))
        for gen, tipo, fig in RE_REL.findall(blocco):
            tabelle.update((gen, fig))
            (continue_ if tipo == "--" else tratteggiate).add((fig, gen))
    return tabelle, continue_, tratteggiate


def da_html(testo: str) -> tuple:
    """(tabelle, coppie continue, coppie tratteggiate) dalla prima figura 'Panoramica'."""
    for svg in re.findall(r"<svg.*?</svg>", testo, re.S):
        if re.search(r'aria-label="Panoramica', svg):
            break
    else:
        raise NonGestito("figura 'Panoramica' non trovata nell'HTML")
    tabelle = {html.unescape(t) for t in re.findall(r'class="node">\s*<title>(.*?)</title>', svg, re.S)}
    continue_, tratteggiate = set(), set()
    for titolo, gruppo in re.findall(r'class="edge">\s*<title>(.*?)</title>(.*?)</g>', svg, re.S):
        fig, gen = html.unescape(titolo).split("->")
        (tratteggiate if "stroke-dasharray" in gruppo else continue_).add((fig.strip(), gen.strip()))
    return tabelle, continue_, tratteggiate


def confronta(nome: str, atteso_t: set, atteso_fk: set, t: set, c: set, errori: list) -> None:
    for x in sorted(atteso_t - t):
        errori.append(f"{nome}: manca la tabella {x}")
    for x in sorted(t - atteso_t):
        errori.append(f"{nome}: tabella {x} non presente nelle migrazioni")
    for f, g in sorted(atteso_fk - c):
        errori.append(f"{nome}: manca la chiave esterna {f} -> {g}")
    for f, g in sorted(c - atteso_fk):
        errori.append(f"{nome}: relazione continua {f} -> {g} senza chiave esterna nelle migrazioni")


def frasi(nome: str, testo: str, schemi: list, errori: list, avvisi: list) -> None:
    """schemi: (regex, valore atteso, descrizione). Ogni occorrenza trovata deve valere il valore atteso."""
    for rx, atteso, descr in schemi:
        trovati = re.findall(rx, testo)
        if not trovati:
            avvisi.append(f"{nome}: frase non trovata ({descr}); il testo e' cambiato o va controllato a mano")
        for v in trovati:
            v = v if isinstance(v, str) else v[-1]
            msg = f"{nome}: {descr}: scritto {v}, attuale {atteso}"
            if int(v) != atteso and msg not in errori:
                errori.append(msg)


def main(argv: list) -> int:
    pagina_html = DOC_HTML
    if "--html" in argv:
        i = argv.index("--html")
        pagina_html = Path(argv[i + 1]).resolve()
    errori, avvisi = [], []
    try:
        tabelle, fk, ultima = schema_da_migrazioni()
        for percorso in (DOC_MD, pagina_html):
            if not percorso.is_file():
                raise NonGestito(f"file non trovato: {percorso}")
        coppie_fk = {(f, g) for f, g, _ in fk}
        if len(coppie_fk) != len(fk):
            avvisi.append("le migrazioni hanno piu' chiavi esterne fra la stessa coppia di tabelle: "
                          "i documenti, che disegnano una sola linea per coppia, le contano una volta")
        md_t, md_c, md_l = da_mermaid(DOC_MD.read_text(encoding="utf-8"))
        testo_html = pagina_html.read_text(encoding="utf-8")
        h_t, h_c, h_l = da_html(testo_html)
    except NonGestito as e:
        print(f"Controllo non affidabile: {e}")
        return 2

    print(f"Migrazioni: V1-V{ultima}, {len(tabelle)} tabelle, {len(fk)} chiavi esterne.")
    confronta("docs/diagramma-er.md", tabelle, coppie_fk, md_t, md_c, errori)
    confronta(pagina_html.name, tabelle, coppie_fk, h_t, h_c, errori)

    if md_l != h_l:
        for f, g in sorted(md_l - h_l):
            errori.append(f"relazione logica {f} -> {g} nel Mermaid ma non nell'HTML")
        for f, g in sorted(h_l - md_l):
            errori.append(f"relazione logica {f} -> {g} nell'HTML ma non nel Mermaid")
    for f, g in sorted((md_l | h_l) & coppie_fk):
        errori.append(f"relazione {f} -> {g} dichiarata sia logica sia come chiave esterna")
    n_log = len(md_l)

    testo_md = DOC_MD.read_text(encoding="utf-8")
    frasi("docs/diagramma-er.md", testo_md, [
        (r"(\d+) tabelle e \d+ chiavi esterne", len(tabelle), "totale delle tabelle"),
        (r"\d+ tabelle e (\d+) chiavi esterne", len(fk), "totale delle chiavi esterne"),
        (r"`V1`-`V(\d+)`", ultima, "ultima migrazione"),
    ], errori, avvisi)
    frasi(pagina_html.name, testo_html, [
        (r"<strong>(\d+) tabelle</strong>", len(tabelle), "totale delle tabelle (sintesi)"),
        (r"<strong>(\d+) vincoli FOREIGN KEY</strong>", len(fk), "totale delle chiavi esterne (sintesi)"),
        (r"(\d+) relazioni logiche senza vincolo", n_log, "totale delle relazioni logiche"),
        (r'aria-label="Panoramica: le (\d+) tabelle', len(tabelle), "titolo della panoramica"),
        (r"Flyway V1-V(\d+)", ultima, "ultima migrazione (copertina)"),
    ], errori, avvisi)

    for a in avvisi:
        print(f"Avviso: {a}")
    if errori:
        print(f"{len(errori)} divergenze:")
        for e in errori:
            print(f"  - {e}")
        print("Aggiorna il Mermaid e la pagina HTML, poi rilancia lo script.")
        return 1
    print(f"Allineato: {len(tabelle)} tabelle, {len(fk)} chiavi esterne, {n_log} relazioni logiche "
          "in migrazioni, Mermaid e HTML.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
