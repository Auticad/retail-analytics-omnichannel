"""M3-bis (facoltativo) - La stessa aggregazione di M3, eseguita anche da MySQL da solo.

Uso:   python 04_mysql_nativo.py
Esito: una tabella con il tempo mediano (5 prove) su quattro sorgenti:
       MySQL da solo (la query gira dentro MySQL e torna solo il risultato),
       MySQL letto tramite l'estensione di DuckDB, CSV e Parquet.
Servono i file di M1 (Parquet) e, per la riga CSV, quelli di M3. MySQL e' aperto in sola lettura.
I tempi dipendono dal PC e dalla cache: sono un ordine di grandezza, non una misura di laboratorio.
"""
import statistics
import time

from comune import connetti, percorso_csv, percorso_parquet, sql_path

PROVE = 5
AGG_DUCKDB = "SELECT year(sale_date) AS anno, sum(amount) AS importo, count(*) AS righe FROM {src} GROUP BY 1 ORDER BY 1"
AGG_MYSQL = "SELECT YEAR(sale_date) AS anno, SUM(amount) AS importo, COUNT(*) AS righe FROM sale GROUP BY 1 ORDER BY 1"


def mediana_ms(con, sql: str):
    """Esegue la query PROVE volte e restituisce (mediana in ms, risultato dell'ultima prova)."""
    tempi = []
    risultato = None
    for _ in range(PROVE):
        inizio = time.perf_counter()
        risultato = con.execute(sql).fetchall()
        tempi.append(time.perf_counter() - inizio)
    return statistics.median(tempi) * 1000, risultato


def stessi_risultati(a, b) -> bool:
    """Anni e righe devono coincidere; gli importi con tolleranza di 5 centesimi (il CSV viene letto come numero decimale)."""
    if len(a) != len(b):
        return False
    return all(int(x[0]) == int(y[0]) and int(x[2]) == int(y[2]) and abs(float(x[1]) - float(y[1])) <= 0.05
               for x, y in zip(a, b))


def main() -> None:
    con = connetti()
    sorgenti = {
        "MySQL da solo (mysql_query)": f"SELECT * FROM mysql_query('my', '{AGG_MYSQL}')",
        "MySQL tramite estensione": AGG_DUCKDB.format(src="my.sale"),
    }
    if percorso_csv("sale").exists():
        sorgenti["CSV"] = AGG_DUCKDB.format(src=f"read_csv('{sql_path(percorso_csv('sale'))}', header = true)")
    else:
        print("CSV non trovato: lancia prima 03_dimensioni_e_tempi.py (la riga CSV viene saltata)")
    sorgenti["Parquet"] = AGG_DUCKDB.format(src=f"read_parquet('{sql_path(percorso_parquet('sale'))}')")

    print(f"Tempi mediani dell'aggregazione per anno su sale ({PROVE} prove)")
    ms, risultati = {}, {}
    for nome, sql in sorgenti.items():
        ms[nome], risultati[nome] = mediana_ms(con, sql)
        print(f"{nome:<30}{ms[nome]:>10.0f} ms")

    riferimento = risultati["Parquet"]
    uguali = all(stessi_risultati(r, riferimento) for r in risultati.values())
    print("\nRisultati identici su tutte le sorgenti:", "si" if uguali else
          "NO (MySQL puo' avere ricevuto righe dopo l'export: rifai M1 e rilancia)")
    if ms["Parquet"] > 0:
        print(f"Tempo di MySQL da solo diviso tempo di Parquet: {ms['MySQL da solo (mysql_query)'] / ms['Parquet']:.1f}")


if __name__ == "__main__":
    main()
