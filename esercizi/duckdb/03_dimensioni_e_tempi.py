"""M3 - Dimensione dei file e tempi di una stessa aggregazione: CSV, Parquet, MySQL.

Uso:   python 03_dimensioni_e_tempi.py
Esito: due tabelle da copiare in APPUNTI.md (dimensioni; tempi mediani su 5 prove).
I tempi dipendono dal PC e dalla cache: sono un ordine di grandezza, non una misura di laboratorio.
"""
import statistics
import time

from comune import CSV, TABELLE, connetti, percorso_csv, percorso_parquet, sql_path

AGGREGAZIONE = "SELECT year(sale_date) AS anno, sum(amount) AS importo, count(*) AS righe FROM {src} GROUP BY 1 ORDER BY 1"
PROVE = 5


def mediana_secondi(con, sql: str) -> float:
    tempi = []
    for _ in range(PROVE):
        inizio = time.perf_counter()
        con.execute(sql).fetchall()
        tempi.append(time.perf_counter() - inizio)
    return statistics.median(tempi)


def main() -> None:
    CSV.mkdir(parents=True, exist_ok=True)
    con = connetti()

    print("Dimensioni (MB)")
    print(f"{'tabella':<20}{'CSV':>10}{'Parquet':>10}{'rapporto':>10}")
    for t in TABELLE:
        csv = percorso_csv(t)
        if not csv.exists():
            con.execute(f"COPY (SELECT * FROM my.{t}) TO '{sql_path(csv)}' (FORMAT csv, HEADER)")
        mb_csv = csv.stat().st_size / 1024 / 1024
        mb_pq = percorso_parquet(t).stat().st_size / 1024 / 1024
        print(f"{t:<20}{mb_csv:>10.1f}{mb_pq:>10.1f}{mb_csv / mb_pq:>9.1f}x")

    print(f"\nTempi mediani di '{AGGREGAZIONE.split(' FROM')[0]}...' su sale ({PROVE} prove)")
    sorgenti = {
        "MySQL": "my.sale",
        "CSV": f"read_csv('{sql_path(percorso_csv('sale'))}', header = true)",
        "Parquet": f"read_parquet('{sql_path(percorso_parquet('sale'))}')",
    }
    for nome, src in sorgenti.items():
        secondi = mediana_secondi(con, AGGREGAZIONE.format(src=src))
        print(f"{nome:<10}{secondi * 1000:>10.0f} ms")


if __name__ == "__main__":
    main()
