"""Ricrea la cartella dati/ (Parquet e CSV) leggendo MySQL in sola lettura.

dati/ non si versiona: con le cifre dell'8/12/2026 pesa circa 260 MB e il repository e' pubblico. Questo script la
ricostruisce, cosi' le simulazioni dell'esercizio (02, 03, 04) si possono ripetere su un computer nuovo o dopo aver
cancellato la cartella.

Uso:   python ricrea_dati.py                  # crea solo i file che mancano
       python ricrea_dati.py --forza          # riscrive tutto (ad esempio dopo il ciclo serale)
       python ricrea_dati.py --solo-parquet   # salta i CSV (servono solo a 03 e 04)
Esito: righe, dimensione e secondi per file; poi il confronto fra le righe dei file e quelle di MySQL.
       Codice di uscita 0 = coincidono, 1 = differiscono (file piu' vecchi di MySQL: rilancia con --forza),
       2 = rifiuta di partire perche' e' in corso il ciclo serale.
Non eseguire fra le 18:45 e le 19:30 (ciclo serale): --anche-di-sera toglie il rifiuto.
"""
import argparse
import os
import sys
import time
from datetime import datetime, time as ora
from pathlib import Path

from comune import CSV, PARQUET, TABELLE, connetti, percorso_csv, percorso_parquet, sql_path

INIZIO_CICLO, FINE_CICLO = ora(18, 45), ora(19, 30)


def in_ciclo_serale(adesso: datetime) -> bool:
    return INIZIO_CICLO <= adesso.time() <= FINE_CICLO


def scrivi(con, tabella: str, destinazione: Path, formato: str) -> float:
    """Esporta in un file temporaneo e lo rinomina a esportazione finita: un'interruzione non lascia file a meta'."""
    temporaneo = destinazione.with_name(destinazione.name + ".tmp")
    temporaneo.unlink(missing_ok=True)
    opzioni = "FORMAT parquet, COMPRESSION zstd" if formato == "parquet" else "FORMAT csv, HEADER"
    inizio = time.perf_counter()
    # COPY legge da MySQL in modo continuo e scrive il file senza caricare la tabella in memoria
    con.execute(f"COPY (SELECT * FROM my.{tabella}) TO '{sql_path(temporaneo)}' ({opzioni})")
    os.replace(temporaneo, destinazione)
    return time.perf_counter() - inizio


def righe_del_file(con, destinazione: Path, formato: str) -> int:
    lettura = "read_parquet('%s')" if formato == "parquet" else "read_csv('%s', header = true)"
    return con.execute(f"SELECT count(*) FROM {lettura % sql_path(destinazione)}").fetchone()[0]


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description="Ricrea dati/ (Parquet e CSV) da MySQL, in sola lettura.")
    p.add_argument("--forza", action="store_true", help="riscrive anche i file gia' presenti")
    p.add_argument("--solo-parquet", action="store_true", help="non crea i CSV")
    p.add_argument("--anche-di-sera", action="store_true", help="non rifiutare fra le 18:45 e le 19:30")
    args = p.parse_args(argv)

    if in_ciclo_serale(datetime.now()) and not args.anche_di_sera:
        print("Rifiuto di partire: fra le 18:45 e le 19:30 gira il ciclo serale. Riprova dopo, oppure usa --anche-di-sera.")
        return 2

    formati = [("parquet", percorso_parquet)] + ([] if args.solo_parquet else [("csv", percorso_csv)])
    PARQUET.mkdir(parents=True, exist_ok=True)
    if not args.solo_parquet:
        CSV.mkdir(parents=True, exist_ok=True)

    con = connetti()
    differenze = 0
    print(f"{'tabella':<20}{'formato':<9}{'righe file':>12}{'righe MySQL':>13}{'MB':>9}  esito")
    for tabella in TABELLE:
        righe_mysql = con.execute(f"SELECT count(*) FROM my.{tabella}").fetchone()[0]
        for formato, percorso_di in formati:
            destinazione = percorso_di(tabella)
            if destinazione.exists() and not args.forza:
                esito = "gia' presente"
            else:
                esito = f"scritto in {scrivi(con, tabella, destinazione, formato):.1f} s"
            righe_file = righe_del_file(con, destinazione, formato)
            mb = destinazione.stat().st_size / 1024 / 1024
            if righe_file != righe_mysql:
                differenze += 1
                esito += "  DIFFERENTE: rilancia con --forza"
            print(f"{tabella:<20}{formato:<9}{righe_file:>12,}{righe_mysql:>13,}{mb:>9.1f}  {esito}")

    if differenze:
        print(f"\n{differenze} file con un numero di righe diverso da MySQL (il ciclo serale aggiunge righe a MySQL).")
        return 1
    print("\nTutti i file hanno le stesse righe di MySQL. Per il confronto sui risultati: python 02_confronto.py")
    return 0


if __name__ == "__main__":
    sys.exit(main())
