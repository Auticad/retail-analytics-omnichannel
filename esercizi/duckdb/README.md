# Esercizio DuckDB e Parquet

Esercizio didattico, separato dall'applicazione: esporta alcune tabelle di MySQL in file Parquet, interroga i file con
DuckDB e verifica che conteggi e somme coincidano con quelli di MySQL.

- MySQL e' aperto **solo in lettura** (`READ_ONLY`): nessuno script scrive nel database.
- I dati sono quelli generati dall'applicazione (nessun dato reale).
- I file esportati stanno in `dati/` e **non si versionano** (`.gitignore`): il repository e' pubblico.
- Ambiente Python separato (`.venv` in questa cartella), diverso da quello di TensorFlow.

## Passi

```powershell
cd retail-analytics\esercizi\duckdb
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
$env:RETAIL_DB_PASSWORD = Read-Host "Password MySQL (utente retail)" -MaskInput
python 01_export_parquet.py        # M1: tabelle -> Parquet
python 02_confronto.py             # M2: stessi risultati su MySQL e Parquet (codice di uscita 0 = tutto uguale)
python 03_dimensioni_e_tempi.py    # M3: dimensioni e tempi, da copiare in APPUNTI.md
python 04_mysql_nativo.py         # M3-bis, facoltativo: tempo di MySQL eseguito da solo (mysql_query)
```

Variabili facoltative: `RETAIL_DB_HOST` (127.0.0.1), `RETAIL_DB_PORT` (3310), `RETAIL_DB_USER` (retail),
`RETAIL_DB_NAME` (retail_analytics). Non eseguire fra le 18:45 e le 19:30 (ciclo serale).
