"""M2 - Stesse domande su MySQL e su Parquet: i risultati devono coincidere.

Criterio di riuscita: conteggi e somme identici. Lo script termina con codice 1 se una differenza compare.
Uso:   python 02_confronto.py
"""
import sys

from comune import TABELLE, connetti, percorso_parquet, sql_path

# (descrizione, query con segnaposto {t} per la tabella)
CONTROLLI = [
    ("righe di sale", "SELECT count(*) FROM {sale}"),
    ("righe di sales_transaction", "SELECT count(*) FROM {sales_transaction}"),
    ("righe di store_traffic", "SELECT count(*) FROM {store_traffic}"),
    ("righe di store", "SELECT count(*) FROM {store}"),
    ("somma importo sale", "SELECT sum(amount) FROM {sale}"),
    ("somma incasso sales_transaction", "SELECT sum(total_amount) FROM {sales_transaction}"),
    ("somma visitatori", "SELECT sum(visitors) FROM {store_traffic}"),
    ("vendite per anno (anno, righe, importo)",
     "SELECT year(sale_date) AS anno, count(*) AS righe, sum(amount) AS importo FROM {sale} GROUP BY 1 ORDER BY 1"),
    ("incasso 2025 per negozio (primi 5)",
     "SELECT s.code, sum(t.total_amount) AS incasso FROM {sales_transaction} t JOIN {store} s ON s.id = t.store_id "
     "WHERE year(t.business_date) = 2025 GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 5"),
]


def sorgenti(origine: str) -> dict:
    if origine == "mysql":
        return {t: f"my.{t}" for t in TABELLE}
    return {t: f"read_parquet('{sql_path(percorso_parquet(t))}')" for t in TABELLE}


def main() -> int:
    con = connetti()
    differenze = 0
    for descrizione, modello in CONTROLLI:
        risultati = {}
        for origine in ("mysql", "parquet"):
            risultati[origine] = con.execute(modello.format(**sorgenti(origine))).fetchall()
        uguale = risultati["mysql"] == risultati["parquet"]
        differenze += 0 if uguale else 1
        print(f"[{'OK ' if uguale else 'DIFF'}] {descrizione}")
        if not uguale:
            print("   MySQL  :", risultati["mysql"][:5])
            print("   Parquet:", risultati["parquet"][:5])
    print(f"\nControlli: {len(CONTROLLI)}  differenze: {differenze}")
    return 1 if differenze else 0


if __name__ == "__main__":
    sys.exit(main())
