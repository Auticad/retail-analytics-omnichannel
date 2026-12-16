"""Controlla (e, se richiesto, ripulisce) i workflow n8n esportati in n8n/.

Un'esportazione di n8n non contiene i segreti delle credenziali, ma porta con se' dati che non servono a chi
legge il repository: l'identificativo dell'istanza, gli ID dei workflow e delle credenziali, il riferimento al
flusso degli errori e lo stato «attivo». Lo script li toglie e segnala valori che sembrano segreti.

Uso:   python scripts/prove/pulisci_export_n8n.py            solo controllo
       python scripts/prove/pulisci_export_n8n.py --scrivi   riscrive i file ripuliti
Esito: codice 0 = nulla da pulire e nessun sospetto; 1 = c'e' da pulire; 2 = valore sospetto (mai stampato).
Dopo una nuova esportazione da n8n rilancia lo script con --scrivi prima di fare il commit.
Solo libreria standard.
"""
import json
import re
import sys
from pathlib import Path

CARTELLA = Path(__file__).resolve().parents[2] / "n8n"

# Valori che sembrano segreti o dati personali: se compaiono, lo script si ferma e non li stampa
SOSPETTI = {
    "indirizzo email": re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}"),
    "chiave in stile OpenAI": re.compile(r"\bsk-[A-Za-z0-9_-]{16,}"),
    "token Bearer scritto per esteso": re.compile(r"Bearer\s+(?!\{\{)[A-Za-z0-9._~+/-]{16,}"),
    "stringa esadecimale lunga fuori da meta.instanceId": re.compile(r"\b[0-9a-fA-F]{40,}\b"),
    "chat Telegram numerica": re.compile(r'"chatId":\s*"?-?\d{6,}'),
}


def ripulisci(d: dict) -> list:
    """Modifica d sul posto e restituisce l'elenco di che cosa e' stato tolto o cambiato."""
    fatto = []

    def togli(chiave, contenitore=d, nome=None):
        if chiave in contenitore:
            del contenitore[chiave]
            fatto.append(nome or chiave)

    togli("id", nome="id del workflow")
    togli("versionId")
    togli("staticData")
    if d.get("active") is not False:
        d["active"] = False
        fatto.append("active -> false (si attiva a mano dopo l'import)")
    if d.get("pinData"):
        d["pinData"] = {}
        fatto.append("pinData svuotato")
    meta = d.get("meta") or {}
    if set(meta) != {"templateCredsSetupCompleted"} or meta.get("templateCredsSetupCompleted") is not False:
        d["meta"] = {"templateCredsSetupCompleted": False}
        fatto.append("meta (instanceId e altro)")
    togli("errorWorkflow", d.get("settings", {}), "settings.errorWorkflow (si collega dopo l'import)")

    for n in d.get("nodes", []):
        for cred in (n.get("credentials") or {}).values():
            if cred.get("id"):
                cred["id"] = ""
                fatto.append(f"id della credenziale «{cred.get('name')}»")
        if n.get("type", "").endswith("executeWorkflow"):
            rl = n.get("parameters", {}).get("workflowId")
            if isinstance(rl, dict) and rl.get("value"):
                rl["value"] = ""
                rl.pop("cachedResultUrl", None)
                fatto.append(f"sotto-workflow del nodo «{n.get('name')}» (si sceglie dopo l'import)")
    # nomi di credenziali e altri campi restano: i nomi servono a chi importa per sapere quali credenziali creare
    return fatto


def main() -> int:
    scrivi = "--scrivi" in sys.argv
    codice = 0
    for percorso in sorted(CARTELLA.glob("*.json")):
        testo = percorso.read_text(encoding="utf-8")
        d = json.loads(testo)
        fine_riga = "\n" if testo.endswith("\n") else ""
        fatto = ripulisci(d)
        nuovo = json.dumps(d, indent=2, ensure_ascii=False) + fine_riga
        # il controllo dei sospetti guarda il testo ripulito: instanceId e ID interni sono gia' stati tolti
        sospetti = [nome for nome, rx in SOSPETTI.items() if rx.search(nuovo)]
        if sospetti:
            print(f"[SOSPETTO] {percorso.name}: {', '.join(sospetti)} (valore non stampato)")
            codice = max(codice, 2)
        if fatto:
            print(f"[DA PULIRE] {percorso.name}: {len(fatto)} voci")
            for voce in dict.fromkeys(fatto):
                print("   -", voce)
            if scrivi:
                percorso.write_text(nuovo, encoding="utf-8", newline="\n")
                print("   riscritto")
            else:
                codice = max(codice, 1)
        else:
            print(f"[OK] {percorso.name}")
    return codice


if __name__ == "__main__":
    sys.exit(main())
