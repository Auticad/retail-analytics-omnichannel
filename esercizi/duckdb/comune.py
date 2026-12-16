"""Funzioni condivise dagli script dell'esercizio DuckDB.

MySQL viene aperto SOLO IN LETTURA (READ_ONLY): nessuno script scrive nel database dell'applicazione.
La password non sta in nessun file: si legge dalla variabile RETAIL_DB_PASSWORD oppure la si digita.
"""
import getpass
import os
from pathlib import Path

import duckdb

QUI = Path(__file__).resolve().parent
DATI = QUI / "dati"          # fuori da git (vedi .gitignore): Parquet e CSV non si versionano
PARQUET = DATI / "parquet"
CSV = DATI / "csv"

# Tabelle esportate: solo dati generati dall'applicazione (nessun dato reale)
TABELLE = ["store", "sales_transaction", "sale", "store_traffic"]


def connetti() -> duckdb.DuckDBPyConnection:
    """Apre DuckDB in memoria e collega MySQL come catalogo 'my' (sola lettura)."""
    host = os.environ.get("RETAIL_DB_HOST", "127.0.0.1")
    porta = os.environ.get("RETAIL_DB_PORT", "3310")
    utente = os.environ.get("RETAIL_DB_USER", "retail")
    nome = os.environ.get("RETAIL_DB_NAME", "retail_analytics")
    password = os.environ.get("RETAIL_DB_PASSWORD") or getpass.getpass("Password MySQL (utente %s): " % utente)

    con = duckdb.connect()
    con.execute("INSTALL mysql")
    con.execute("LOAD mysql")
    con.execute(
        "CREATE SECRET retail_mysql (TYPE mysql, HOST ?, PORT ?, USER ?, PASSWORD ?, DATABASE ?)",
        [host, int(porta), utente, password, nome],
    )
    con.execute("ATTACH '' AS my (TYPE mysql, SECRET retail_mysql, READ_ONLY)")
    return con


def percorso_parquet(tabella: str) -> Path:
    return PARQUET / f"{tabella}.parquet"


def percorso_csv(tabella: str) -> Path:
    return CSV / f"{tabella}.csv"


def sql_path(p: Path) -> str:
    """Percorso adatto a una stringa SQL (barre dritte anche su Windows)."""
    return str(p).replace("\\", "/")
