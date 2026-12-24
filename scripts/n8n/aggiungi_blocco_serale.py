"""Aggiunge il blocco serale a un export del workflow n8n «Retail Analytics - report e commento».

Uso:   python scripts/n8n/aggiungi_blocco_serale.py ESPORTATO.json NUOVO.json

Legge il workflow esportato dal proprio n8n (con chat, indirizzi e credenziali gia' impostati), aggiunge i nodi del
blocco serale e scrive un file da importare. Non stampa nessun valore dei parametri. Il file esportato contiene dati
personali: tienilo fuori dal repository. Solo libreria standard.

Prima:  Immagine della sintesi -> [foto, email]
Dopo:   Immagine della sintesi -> Testo del blocco -> Immagine del blocco -> Unisci blocco
        Unisci blocco -> [email, foto della sintesi, C'e' il blocco? -> foto del blocco | avviso]
Se il blocco non risponde, la sintesi parte lo stesso; se manca solo l'immagine, il testo arriva come messaggio.
"""
import json
import sys
import uuid
from pathlib import Path

SINTESI = "Immagine della sintesi"
FOTO = "Foto con commento su Telegram"
EMAIL = "Send an Email"
TESTO = "Testo del blocco"
IMMAGINE = "Immagine del blocco"
UNISCI = "Unisci blocco"
SCELTA = "C'è il blocco?"
FOTO_BLOCCO = "Foto del blocco su Telegram"
AVVISO = "Avviso: blocco non disponibile"

# Il codice del nodo «Unisci blocco»
CODICE = r"""// Blocco serale: rimette insieme la sintesi del giorno e il blocco. Se il blocco manca, la sintesi parte lo stesso.
const sintesi = $('Immagine della sintesi').first();
const t = $('Testo del blocco').first().json ?? {};
const testo = typeof t.text === 'string' ? t.text : '';
const arrivo = $input.first();
const blocco = arrivo.binary?.blocco;
const binary = { data: sintesi.binary.data };
if (blocco) binary.blocco = blocco;

const errore = arrivo.json?.error;
const grezzo = String((typeof errore === 'string' ? errore : errore?.message) ?? '');
// Solo il codice di stato o la prima riga: il corpo di una pagina di errore non serve su Telegram
const stato = grezzo.match(/^\s*(\d{3})\b/)?.[1] ?? grezzo.match(/status code (\d{3})/i)?.[1];
// Senza i segni del Markdown: il nodo Telegram li interpreta e rifiuterebbe il messaggio
const motivo = stato ? 'errore HTTP ' + stato
  : (grezzo.split('\n')[0].replace(/[_*`\[\]]/g, ' ').slice(0, 120) || 'nessuna risposta dall\'applicazione');

// Collegamenti alle tre pagine: solo se reportUrl e' l'indirizzo di un report del servizio Power BI
const reportUrl = String($('Parametri').first().json.reportUrl ?? '');
const base = reportUrl.match(/^https:\/\/app\.powerbi\.com\/groups\/[^\/?#]+\/reports\/[0-9a-f-]{36}/i)?.[0];
const pagine = base ? [
  ['Previsioni', '8b17d82b4d0990027e50'],
  ['Magazzino e resi', '0f942d71c373c2162c46'],
  ['Assortimento e saldi', '36a95839db5010da4694']
] : [];

const sicuro = (s) => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
let html = '<h3 style="color:#066fd1;margin:18px 0 8px">Previsioni, magazzino e assortimento</h3>';
html += testo
  ? '<p>' + sicuro(testo).replace(/\n/g, '<br>') + '</p>'
  : '<p>Il testo del blocco non è disponibile stasera.</p>';
if (pagine.length) {
  html += '<p>Nel report: ' + pagine.map(([nome, id]) => '<a href="' + base + '/' + id + '">' + nome + '</a>')
    .join(' · ') + '</p>';
}

return [{ json: { testo, html, conImmagine: Boolean(blocco), motivo }, binary }];"""

CHAT = "={{ $('Parametri').first().json.chatId }}"


def errore(messaggio: str):
    print("ERRORE: " + messaggio)
    sys.exit(1)


def aggiungi(flusso: dict) -> dict:
    nodi = {n["name"]: n for n in flusso.get("nodes", [])}
    for nome in ("Parametri", SINTESI, FOTO, EMAIL):
        if nome not in nodi:
            errore(f"nel file manca il nodo «{nome}»: è il workflow «Retail Analytics - report e commento»?")
    if TESTO in nodi:
        errore("il blocco serale è già presente in questo workflow: non serve rifare il passaggio")

    collegamenti = flusso["connections"]
    uscite = collegamenti.get(SINTESI, {}).get("main", [[]])
    dopo = [c["node"] for c in uscite[0]]
    if FOTO not in dopo or EMAIL not in dopo:
        errore(f"«{SINTESI}» non è collegato a «{FOTO}» e «{EMAIL}» come nel flusso originale")

    immagine_sintesi, foto, email = nodi[SINTESI], nodi[FOTO], nodi[EMAIL]
    html = email["parameters"].get("html", "")
    if not (html.startswith("={{") and html.rstrip().endswith("}}")):
        errore(f"il campo HTML di «{EMAIL}» non è un'espressione: aggiornalo a mano")

    x, y = immagine_sintesi["position"]
    # Spazio per i tre nodi nuovi: tutto ciò che sta a destra dell'immagine si sposta
    for n in flusso["nodes"]:
        if n["position"][0] > x:
            n["position"] = [n["position"][0] + 660, n["position"][1]]

    def nodo(nome, tipo, versione, posizione, parametri, **altro):
        return {"parameters": parametri, "id": str(uuid.uuid5(uuid.NAMESPACE_URL, "blocco-serale/" + nome)),
                "name": nome, "type": tipo, "typeVersion": versione, "position": posizione, **altro}

    def richiesta(nome, percorso, posizione, opzioni):
        parametri = json.loads(json.dumps(immagine_sintesi["parameters"]))
        parametri["url"] = "={{ $('Parametri').first().json.baseUrl }}" + percorso
        parametri["options"] = opzioni
        return nodo(nome, "n8n-nodes-base.httpRequest", immagine_sintesi["typeVersion"], posizione, parametri,
                    retryOnFail=True, maxTries=2, waitBetweenTries=5000, onError="continueRegularOutput",
                    alwaysOutputData=True, credentials=immagine_sintesi.get("credentials", {}))

    def telegram(nome, posizione, parametri):
        return nodo(nome, "n8n-nodes-base.telegram", foto["typeVersion"], posizione, parametri,
                    webhookId=str(uuid.uuid5(uuid.NAMESPACE_URL, "blocco-serale/webhook/" + nome)),
                    credentials=foto.get("credentials", {}))

    basso = max(n["position"][1] for n in flusso["nodes"]) + 200
    destra = foto["position"][0]
    flusso["nodes"] += [
        richiesta(TESTO, "/api/v1/kpi/evening-block/text", [x + 220, y], {"timeout": 60000}),
        richiesta(IMMAGINE, "/api/v1/kpi/evening-block", [x + 440, y],
                  {"response": {"response": {"responseFormat": "file", "outputPropertyName": "blocco"}},
                   "timeout": 60000}),
        nodo(UNISCI, "n8n-nodes-base.code", 2, [x + 660, y], {"jsCode": CODICE}),
        nodo(SCELTA, "n8n-nodes-base.if", 2.2, [destra, basso], {
            "conditions": {
                "options": {"caseSensitive": True, "leftValue": "", "typeValidation": "strict", "version": 2},
                "conditions": [{"id": str(uuid.uuid5(uuid.NAMESPACE_URL, "blocco-serale/condizione")),
                                "leftValue": "={{ $json.conImmagine }}", "rightValue": "",
                                "operator": {"type": "boolean", "operation": "true", "singleValue": True}}],
                "combinator": "and"},
            "options": {}}),
        telegram(FOTO_BLOCCO, [destra + 280, basso], {
            "operation": "sendPhoto", "chatId": CHAT, "binaryData": True, "binaryPropertyName": "blocco",
            "additionalFields": {"caption": "={{ $json.testo.slice(0, 1024) }}"}}),
        telegram(AVVISO, [destra + 280, basso + 190], {
            "chatId": CHAT,
            # Se manca solo l'immagine, il testo parte lo stesso
            "text": "={{ $json.testo ? $json.testo + '\\n\\nImmagine del blocco non disponibile stasera (' "
                    "+ $json.motivo + ').' : 'Previsioni, magazzino e assortimento non disponibili stasera (' "
                    "+ $json.motivo + '). La sintesi del giorno è partita regolarmente.' }}",
            "additionalFields": {"appendAttribution": False}}),
    ]

    # L'email: la sezione del blocco prima della chiusura, e la seconda immagine tra gli allegati
    interno = html[3:].rstrip()[:-2].strip()
    email["parameters"]["html"] = ("={{ (" + interno + ").replace(/<\\/div>$/, () => "
                                   "$('Unisci blocco').first().json.html + '</div>') }}")
    email["parameters"].setdefault("options", {})["fileAttachments"] = "={{ $binary.blocco ? 'data,blocco' : 'data' }}"

    def verso(*nomi):
        return [{"node": n, "type": "main", "index": 0} for n in nomi]

    uscite[0] = [c for c in uscite[0] if c["node"] not in (FOTO, EMAIL)] + verso(TESTO)
    collegamenti[SINTESI]["main"] = uscite
    collegamenti[TESTO] = {"main": [verso(IMMAGINE)]}
    collegamenti[IMMAGINE] = {"main": [verso(UNISCI)]}
    collegamenti[UNISCI] = {"main": [verso(EMAIL, FOTO, SCELTA)]}
    collegamenti[SCELTA] = {"main": [verso(FOTO_BLOCCO), verso(AVVISO)]}

    for n in flusso["nodes"]:
        if n["name"] == "Nota" and "Blocco serale" not in n["parameters"].get("content", ""):
            n["parameters"]["content"] += ("\nBlocco serale: dopo l'immagine della sintesi arrivano testo e immagine "
                                           "di previsioni, magazzino e assortimento; se mancano, parte un avviso.")
    return flusso


def principale(argomenti: list) -> None:
    if len(argomenti) != 2:
        print(__doc__)
        sys.exit(2)
    entrata, uscita = Path(argomenti[0]), Path(argomenti[1])
    if not entrata.is_file():
        errore("il file di partenza non esiste")
    if entrata.resolve() == uscita.resolve():
        errore("il file nuovo deve avere un nome diverso da quello esportato")
    flusso = aggiungi(json.loads(entrata.read_text(encoding="utf-8-sig")))
    uscita.write_text(json.dumps(flusso, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"Fatto: {len(flusso['nodes'])} nodi nel file {uscita.name}. Importalo in n8n al posto del workflow attuale.")


if __name__ == "__main__":
    principale(sys.argv[1:])
