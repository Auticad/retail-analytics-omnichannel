"""Fase 11-ter: prepara 12 mesi del dataset pubblico TheLook eCommerce per lo schema thelook.

Legge i CSV originali (cartella "Looker Ecommerce BigQuery Dataset") e scrive un file .tsv per tabella, nel
formato che LOAD DATA legge senza opzioni: separatore tabulazione, \\N per i valori nulli. Solo libreria standard.

  python scripts/thelook/prepara_thelook.py <cartella dei CSV> <cartella di destinazione>

Cosa fa:
  - periodo: dal 05/12/2022 al 04/12/2023 nel dataset (ordini, righe di quegli ordini con data nel periodo, eventi;
    utenti registrati entro la fine; pezzi di magazzino presenti nel periodo); prodotti e centri di distribuzione
    tutti;
  - date spostate di 156 settimane esatte (1092 giorni): il periodo diventa dal 01/12/2025 al 30/11/2026, con gli
    stessi mesi e lo stesso giorno della settimana. Gli orari restano in UTC, come nel dataset;
  - quello che nel dataset succede dopo la fine del periodo (spedizioni, consegne, resi, vendite dei pezzi) qui non
    è ancora avvenuto: la data diventa nulla e lo stato si ricalcola su ciò che resta;
  - importi presi come euro, senza conversione, arrotondati al centesimo;
  - colonne che il progetto usa con i nomi del progetto; tutte le altre con il nome originale.
"""
import csv
import sys
from datetime import date, datetime, timedelta
from pathlib import Path

SPOSTAMENTO = timedelta(weeks=156)
INIZIO = datetime(2022, 12, 5)
FINE = datetime(2023, 12, 5)  # escluso

csv.field_size_limit(10_000_000)


def istante(valore):
    """'2023-05-07 06:08:40+00:00' o '2024-01-17 19:46:14.316147+00:00' -> datetime UTC senza fuso; '' -> None."""
    return datetime.strptime(valore[:19], "%Y-%m-%d %H:%M:%S") if valore else None


def nel_periodo(t):
    return t is not None and INIZIO <= t < FINE


def sposta(t):
    """Istante spostato nel calendario del progetto; None se manca o se cade dopo la fine del periodo."""
    if t is None or t >= FINE:
        return None
    return (t + SPOSTAMENTO).strftime("%Y-%m-%d %H:%M:%S")


def giorno(t):
    return (t + SPOSTAMENTO).strftime("%Y-%m-%d")


def euro(valore):
    return f"{float(valore):.2f}" if valore != "" else None


def stato(originale, spedito, consegnato, reso, tagliato):
    """Stato alla fine del periodo: quello originale, salvo se il taglio ha tolto una data."""
    if originale == "Cancelled" or not tagliato:
        return originale
    if reso:
        return "Returned"
    if consegnato:
        return "Complete"
    if spedito:
        return "Shipped"
    return "Processing"


def campo(v):
    if v is None:
        return r"\N"
    return str(v).replace("\\", "\\\\").replace("\t", " ").replace("\r", " ").replace("\n", " ")


class Scrittore:
    def __init__(self, cartella, tabella, colonne):
        self.file = open(cartella / f"{tabella}.tsv", "w", encoding="utf-8", newline="\n")
        self.file.write("\t".join(colonne) + "\n")
        self.tabella = tabella
        self.righe = 0

    def riga(self, valori):
        self.file.write("\t".join(campo(v) for v in valori) + "\n")
        self.righe += 1

    def chiudi(self):
        self.file.close()
        print(f"{self.tabella:<22} {self.righe:>9} righe")
        return self.righe


def leggi(origine, nome):
    with open(origine / nome, encoding="utf-8", newline="") as f:
        yield from csv.DictReader(f)


def vuoto(v):
    return None if v == "" else v


def main(origine, destinazione):
    destinazione.mkdir(parents=True, exist_ok=True)

    # centri di distribuzione e prodotti: tutti
    s = Scrittore(destinazione, "distribution_centers", ["id", "name", "latitude", "longitude"])
    for r in leggi(origine, "distribution_centers.csv"):
        s.riga([r["id"], r["name"], r["latitude"], r["longitude"]])
    s.chiudi()

    s = Scrittore(destinazione, "products", ["id", "unit_cost", "category", "name", "brand", "list_price",
                                             "department", "sku", "distribution_center_id"])
    for r in leggi(origine, "products.csv"):
        s.riga([r["id"], euro(r["cost"]), r["category"], vuoto(r["name"]), vuoto(r["brand"]), euro(r["retail_price"]),
                r["department"], r["sku"], r["distribution_center_id"]])
    s.chiudi()

    # ordini del periodo
    ordini = set()
    s = Scrittore(destinazione, "orders", ["transaction_id", "customer_id", "status", "gender", "created_at",
                                           "business_date", "returned_at", "shipped_at", "delivered_at", "units"])
    for r in leggi(origine, "orders.csv"):
        creato = istante(r["created_at"])
        if not nel_periodo(creato):
            continue
        ordini.add(r["order_id"])
        originali = [istante(r["shipped_at"]), istante(r["delivered_at"]), istante(r["returned_at"])]
        spedito, consegnato, reso = (sposta(t) for t in originali)
        tagliato = any(t is not None and t >= FINE for t in originali)
        s.riga([r["order_id"], r["user_id"], stato(r["status"], spedito, consegnato, reso, tagliato), r["gender"],
                sposta(creato), giorno(creato), reso, spedito, consegnato, r["num_of_item"]])
    s.chiudi()

    # righe degli ordini del periodo
    s = Scrittore(destinazione, "order_items", ["id", "transaction_id", "customer_id", "product_id",
                                                "inventory_item_id", "status", "created_at", "sale_date",
                                                "shipped_at", "delivered_at", "returned_at", "unit_price"])
    for r in leggi(origine, "order_items.csv"):
        creato = istante(r["created_at"])
        # la riga ha una data propria, fino a 4 giorni dopo l'ordine: fuori periodo resta fuori (0,5% delle righe)
        if r["order_id"] not in ordini or not nel_periodo(creato):
            continue
        originali = [istante(r["shipped_at"]), istante(r["delivered_at"]), istante(r["returned_at"])]
        spedito, consegnato, reso = (sposta(t) for t in originali)
        tagliato = any(t is not None and t >= FINE for t in originali)
        s.riga([r["id"], r["order_id"], r["user_id"], r["product_id"], r["inventory_item_id"],
                stato(r["status"], spedito, consegnato, reso, tagliato), sposta(creato), giorno(creato),
                spedito, consegnato, reso, euro(r["sale_price"])])
    s.chiudi()

    # utenti registrati entro la fine del periodo
    s = Scrittore(destinazione, "users", ["id", "first_name", "last_name", "email", "age", "gender", "province",
                                          "address_line", "postal_code", "city", "country", "latitude",
                                          "longitude", "traffic_source", "created_at"])
    for r in leggi(origine, "users.csv"):
        creato = istante(r["created_at"])
        if creato is None or creato >= FINE:
            continue
        s.riga([r["id"], r["first_name"], r["last_name"], r["email"], r["age"], r["gender"], r["state"],
                r["street_address"], vuoto(r["postal_code"]), vuoto(r["city"]), r["country"], r["latitude"],
                r["longitude"], r["traffic_source"], sposta(creato)])
    s.chiudi()

    # pezzi di magazzino presenti nel periodo: arrivati prima della fine, non venduti prima dell'inizio
    s = Scrittore(destinazione, "inventory_items", ["id", "product_id", "created_at", "sold_at", "unit_cost",
                                                    "product_category", "product_name", "product_brand",
                                                    "list_price", "product_department", "product_sku",
                                                    "product_distribution_center_id"])
    for r in leggi(origine, "inventory_items.csv"):
        arrivo, vendita = istante(r["created_at"]), istante(r["sold_at"])
        if arrivo is None or arrivo >= FINE or (vendita is not None and vendita < INIZIO):
            continue
        s.riga([r["id"], r["product_id"], sposta(arrivo), sposta(vendita), euro(r["cost"]), r["product_category"],
                vuoto(r["product_name"]), vuoto(r["product_brand"]), euro(r["product_retail_price"]),
                r["product_department"], r["product_sku"], r["product_distribution_center_id"]])
    s.chiudi()

    # eventi di navigazione del periodo
    s = Scrittore(destinazione, "events", ["id", "customer_id", "sequence_number", "session_id", "created_at",
                                           "ip_address", "city", "province", "postal_code", "browser",
                                           "traffic_source", "uri", "event_type"])
    for r in leggi(origine, "events.csv"):
        creato = istante(r["created_at"])
        if not nel_periodo(creato):
            continue
        s.riga([r["id"], vuoto(r["user_id"]), r["sequence_number"], r["session_id"], sposta(creato),
                r["ip_address"], vuoto(r["city"]), vuoto(r["state"]), vuoto(r["postal_code"]), r["browser"],
                r["traffic_source"], r["uri"], r["event_type"]])
    s.chiudi()

    print(f"Periodo nel progetto: {date(2025, 12, 1)} - {date(2026, 11, 30)}; file in {destinazione}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("Uso: python prepara_thelook.py <cartella dei CSV di TheLook> <cartella di destinazione>")
    main(Path(sys.argv[1]), Path(sys.argv[2]))
