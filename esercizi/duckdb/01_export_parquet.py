"""M1 - Esporta le tabelle scelte da MySQL a file Parquet (MySQL solo in lettura).

Uso:   python 01_export_parquet.py
Esito: un file .parquet per tabella in dati/parquet/ e il numero di righe scritte.
"""
import time

from comune import PARQUET, TABELLE, connetti, percorso_parquet, sql_path


def main() -> None:
    PARQUET.mkdir(parents=True, exist_ok=True)
    con = connetti()
    for t in TABELLE:
        inizio = time.perf_counter()
        destinazione = sql_path(percorso_parquet(t))
        # COPY legge da MySQL in modo continuo e scrive il file senza caricare la tabella in memoria
        con.execute(f"COPY (SELECT * FROM my.{t}) TO '{destinazione}' (FORMAT parquet, COMPRESSION zstd)")
        righe = con.execute(f"SELECT count(*) FROM read_parquet('{destinazione}')").fetchone()[0]
        dimensione = percorso_parquet(t).stat().st_size / 1024 / 1024
        print(f"{t:<20} {righe:>10,} righe  {dimensione:8.2f} MB  {time.perf_counter() - inizio:6.1f} s")


if __name__ == "__main__":
    main()
