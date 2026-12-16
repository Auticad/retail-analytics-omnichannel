# Esercizio DuckDB e Parquet

Esercizio didattico, separato dall'applicazione: esporta alcune tabelle di MySQL in file Parquet, interroga i file con
DuckDB e verifica che conteggi e somme coincidano con quelli di MySQL.

- MySQL e' aperto **solo in lettura** (`READ_ONLY`): nessuno script scrive nel database.
- I dati sono quelli generati dall'applicazione (nessun dato reale).
- I file esportati stanno in `dati/` e **non si versionano** (`.gitignore`): il repository e' pubblico e la cartella pesa circa 260 MB. Si ricreano con `ricrea_dati.py` (vedi sotto).
- Ambiente Python separato (`.venv` in questa cartella), diverso da quello di TensorFlow.

## Passi

```powershell
cd retail-analytics\esercizi\duckdb
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
$env:RETAIL_DB_PASSWORD = Read-Host "Password MySQL (utente retail)" -MaskInput
python ricrea_dati.py              # M0: crea dati/ (Parquet e CSV) da MySQL, se non c'e' gia'
python 01_export_parquet.py        # M1: solo Parquet (gia' incluso in ricrea_dati.py)
python 02_confronto.py             # M2: stessi risultati su MySQL e Parquet (codice di uscita 0 = tutto uguale)
python 03_dimensioni_e_tempi.py    # M3: dimensioni e tempi, da copiare in APPUNTI.md
python 04_mysql_nativo.py         # M3-bis, facoltativo: tempo di MySQL eseguito da solo (mysql_query)
```

Variabili facoltative: `RETAIL_DB_HOST` (127.0.0.1), `RETAIL_DB_PORT` (3310), `RETAIL_DB_USER` (retail),
`RETAIL_DB_NAME` (retail_analytics). Non eseguire fra le 18:45 e le 19:30 (ciclo serale).

## Ricreare la cartella dati/

`dati/` non e' nel repository. Su un computer nuovo, o dopo averla cancellata, o dopo che il ciclo serale ha aggiunto righe a MySQL:

```powershell
python ricrea_dati.py                  # crea solo i file che mancano (Parquet e CSV)
python ricrea_dati.py --forza          # riscrive tutto
python ricrea_dati.py --solo-parquet   # salta i CSV (servono solo a 03 e 04)
```

Lo script legge MySQL in sola lettura, scrive ogni file prima in un file temporaneo e lo rinomina a esportazione finita,
poi confronta le righe di ogni file con quelle di MySQL. Codice di uscita 0 = coincidono, 1 = differiscono (rilancia con
`--forza`), 2 = rifiuta di partire fra le 18:45 e le 19:30 (`--anche-di-sera` toglie il rifiuto).
Dopo la ricostruzione `python 02_confronto.py` verifica i risultati.
