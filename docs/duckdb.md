# Esercizio DuckDB e Parquet

Come usare l'esercizio della cartella [`esercizi/duckdb/`](../esercizi/duckdb/): esporta quattro tabelle di MySQL in file Parquet, le interroga con DuckDB e controlla che i risultati coincidano con quelli di MySQL. I file esportati (la cartella `dati/`, circa 260 MB) **non sono nel repository**: li ricrea lo script `ricrea_dati.py`. È un esercizio di apprendimento, **separato dall'applicazione**: non cambia il codice e non rende l'applicazione più veloce. I dati sono quelli generati dall'applicazione, descritti in [architettura-e-dati.md](architettura-e-dati.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### Che cosa fa

```mermaid
flowchart LR
    M[("MySQL<br/>solo lettura")] -->|"ricrea_dati.py (o 01): zstd"| P["Parquet<br/>dati/parquet"]
    M -->|"ricrea_dati.py (o 03): CSV"| C["CSV<br/>dati/csv"]
    M --> Q["02, 03, 04<br/>confronti e tempi"]
    P --> Q
    C --> Q
```

DuckDB gira dentro lo script Python, senza un server: collega MySQL come catalogo `my` (estensione `mysql`, aperto con `READ_ONLY`) e legge i file Parquet e CSV direttamente dal disco.

### Le tabelle esportate

| Tabella | Righe l'8/12/2026 | Parquet | CSV |
|---|---|---|---|
| `store` | 13 | 0,0 MB | 0,0 MB |
| `sales_transaction` | 1.034.888 | 9,7 MB | 102,6 MB |
| `sale` | 1.844.841 | 21,4 MB | 121,7 MB |
| `store_traffic` | 92.856 | 0,1 MB | 1,7 MB |

### Come si usa

Da PowerShell, dalla radice del repository. Serve Python con `pip`; MySQL deve essere acceso con i dati generati.

```powershell
cd esercizi\duckdb
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
$env:RETAIL_DB_PASSWORD = Read-Host "Password MySQL (utente retail)" -MaskInput
python ricrea_dati.py              # M0: crea dati/ (Parquet e CSV) se non c'è già
python 01_export_parquet.py        # M1: tabelle -> Parquet (già incluso in ricrea_dati.py)
python 02_confronto.py             # M2: stessi risultati su MySQL e Parquet
python 03_dimensioni_e_tempi.py    # M3: dimensioni dei file e tempi
python 04_mysql_nativo.py          # M3-bis, facoltativo: MySQL eseguito da solo
```

| Script | Che cosa produce | Esito |
|---|---|---|
| `ricrea_dati.py` | Ricrea `dati/`: per ogni tabella un file Parquet e uno CSV, scritti prima in un file temporaneo e rinominati a fine esportazione; poi confronta le righe di ogni file con quelle di MySQL | Tabella a video; codice di uscita 0 se le righe coincidono, 1 se differiscono, 2 se rifiuta di partire fra le 18:45 e le 19:30 |
| `01_export_parquet.py` | Un file `.parquet` per tabella in `dati/parquet/`, con righe, dimensione e secondi | Elenco a video |
| `02_confronto.py` | 9 controlli (conteggi, somme, vendite per anno, incasso 2025 per negozio) su MySQL e su Parquet | Codice di uscita 0 se tutto coincide, 1 se compare una differenza |
| `03_dimensioni_e_tempi.py` | I CSV delle stesse tabelle, poi dimensioni CSV contro Parquet e tempi mediani (5 prove) | Due tabelle a video, da copiare in `APPUNTI.md` |
| `04_mysql_nativo.py` | Gli stessi tempi con in più MySQL eseguito da solo (`mysql_query`) | Tabella a video e rapporto fra MySQL da solo e Parquet |

`ricrea_dati.py` salta i file già presenti; `--forza` li riscrive (da usare dopo il ciclo serale, che aggiunge righe a MySQL), `--solo-parquet` salta i CSV (servono solo a 03 e 04), `--anche-di-sera` toglie il rifiuto della fascia 18:45-19:30.

Variabili facoltative: `RETAIL_DB_HOST` (predefinito `127.0.0.1`), `RETAIL_DB_PORT` (**3310**), `RETAIL_DB_USER` (`retail`), `RETAIL_DB_NAME` (`retail_analytics`). Con il MySQL di `compose.yaml` la porta è **3311**: imposta `RETAIL_DB_PORT=3311`. Non eseguire fra le 18:45 e le 19:30, quando gira il ciclo serale ([automazioni-e-report.md](automazioni-e-report.md)).

### Che cosa è stato misurato (8/12/2026)

Mediana di 5 prove della stessa aggregazione (`SELECT year(sale_date), sum(amount), count(*) ... GROUP BY 1`) su `sale`:

| Sorgente | Tempo |
|---|---|
| MySQL da solo (`mysql_query`) | 973 ms |
| MySQL letto tramite l'estensione di DuckDB | 1.846 ms (1.879 ms in M3) |
| CSV | 344 ms (350 ms in M3) |
| Parquet | 12 ms (11 ms in M3) |

Il rapporto fra MySQL da solo e Parquet è 81. Il Parquet occupa da 5,7 a 13 volte meno del CSV per le tre tabelle grandi; per `store` (13 righe) è più grande (rapporto 0,5), perché i metadati del file pesano quanto i dati.

## 2. Decisioni e motivi

| Decisione | Motivo |
|---|---|
| MySQL aperto solo in lettura (`READ_ONLY`), nessuno script scrive nel database | L'esercizio non deve poter toccare i dati dell'applicazione |
| `dati/`, `.venv/` e `__pycache__/` esclusi da Git (`.gitignore` della cartella) | Il repository è pubblico e i file esportati sono milioni di righe (circa 260 MB: 227 MB di CSV e 32 MB di Parquet sul disco il 15/12/2026): non servono a chi legge il codice |
| `ricrea_dati.py` al posto dei file | Chi clona il repository, o cancella `dati/`, rifà le stesse simulazioni da MySQL con un solo comando invece di scaricare 260 MB |
| Scrittura in un file temporaneo e rinomina finale | Un'interruzione a metà non lascia un Parquet o un CSV troncato che sembrerebbe valido |
| Controllo delle righe dei file contro MySQL a fine ricostruzione | Un file più vecchio di MySQL (dopo il ciclo serale) viene segnalato, non usato in silenzio |
| Rifiuto di partire fra le 18:45 e le 19:30, salvo `--anche-di-sera` | Stessa regola del ciclo serale, che usa MySQL a quell'ora |
| Solo dati generati dall'applicazione | Nessun dato reale nel repository, nemmeno nei file locali |
| Password mai in un file: variabile `RETAIL_DB_PASSWORD` oppure digitata | Stessa regola delle chiavi dell'applicazione ([sicurezza.md](sicurezza.md)) |
| Ambiente Python separato (`.venv` nella cartella) | Distinto da quello di TensorFlow delle previsioni, per non mescolare le dipendenze |
| `duckdb>=1.4,<2` | L'8/12/2026 l'estensione `mysql` non si caricava su Windows con DuckDB 2.0.1; con la 1.4.5 funzionava |
| Mediana di 5 prove, senza obiettivo di velocità | I tempi servono a capire l'ordine di grandezza fra i formati, non a confrontare prodotti |
| `COPY (SELECT ...) TO ...` per l'esportazione | La tabella viene letta in continuo e scritta nel file senza caricarla tutta in memoria |
| Quarta misura con `mysql_query` (script 04) | La riga «MySQL tramite estensione» non misura MySQL usato da un client normale: le righe viaggiano fino a DuckDB, che poi le somma |

Il motivo della compressione `zstd` non è annotato nei file dell'esercizio: è una scelta del codice, non una conclusione misurata.

## 3. Come si verifica

- **Risultati uguali**: `02_confronto.py` esegue 9 controlli e termina con codice 1 se anche uno solo differisce. L'8/12/2026: 9 controlli, 0 differenze.
- **Risultati uguali su tutte le sorgenti**: `04_mysql_nativo.py` confronta anni, righe e importi fra tutte le sorgenti, con tolleranza di 5 centesimi sugli importi (il CSV viene letto come numero decimale). Se MySQL ha ricevuto righe dopo l'esportazione, stampa «NO»: rifai l'esportazione (M1) e rilancia.
- **Nessuna scrittura su MySQL**: il collegamento è `READ_ONLY`; si legge nel codice di `comune.py`, in un'unica funzione.
- **Nessun dato nel repository**: i file di `dati/` non compaiono in `git status --short`, perché la cartella è esclusa; nel repository restano solo script (compreso `ricrea_dati.py`), `README.md`, `APPUNTI.md`, `requirements.txt` e `.gitignore`. Il 15/12/2026 l'esclusione è stata provata in un repository di prova con lo stesso `.gitignore`: `dati/`, `.venv/` e `__pycache__/` ignorati, i 10 file dell'esercizio tracciabili.
- **`ricrea_dati.py`**: il 15/12/2026 è stato provato con un MySQL simulato (un database DuckDB in memoria con le quattro tabelle): creazione, seconda esecuzione che salta i file, riga aggiunta alla sorgente (uscita 1), `--forza` (uscita 0), rifiuto fra le 18:45 e le 19:30 (uscita 2), `--anche-di-sera`. Nessun file temporaneo rimasto.

```powershell
git status --short            # dati/ e .venv/ non compaiono
python 02_confronto.py; echo $LASTEXITCODE
# 0 = tutto uguale
```

`APPUNTI.md` raccoglie i risultati e le note di chi esegue l'esercizio.

## 4. Limiti dichiarati

- **Misure di un solo giorno e di un solo computer.** Sono dell'8/12/2026, con il MySQL sulla porta 3310; non sono state ripetute sulla porta 3311 né dopo i dati aggiunti dal ciclo serale. Dipendono da cache e carico: sono un ordine di grandezza, non una misura di laboratorio.
- **I 12 ms del Parquet non contano l'esportazione.** La prima esportazione di `sale` ha richiesto 12,7 secondi; ha senso solo se il file viene poi interrogato più volte.
- **La copia invecchia.** Il ciclo serale aggiunge righe a MySQL; i Parquet no, finché non rilanci M1.
- **Parquet non si modifica.** Niente `UPDATE` o `DELETE` su singole righe e nessuna gestione di scritture concorrenti: non sostituisce MySQL per registrare le vendite.
- **Nessun test automatico.** L'unico controllo è `02_confronto.py`; gli script non sono eseguiti dalla verifica del progetto (`verifica.bat`).
- **Non è usato dall'applicazione.** Nessuna lettura di Parquet da Java o da Power BI: è un esercizio a parte.
- **Dipendenza dall'estensione `mysql` di DuckDB.** Con versioni successive alla 1.4 su Windows può non caricarsi (vedi sopra).
- **Gli script 01-04 non sono stati eseguiti per scrivere questa pagina.** È stata scritta leggendoli e riportando i risultati annotati in `APPUNTI.md`. `ricrea_dati.py` è stato provato solo su una sorgente simulata: il collegamento reale a MySQL con l'estensione `mysql` e il tempo di una ricostruzione vera (la sola esportazione di `sale` ha richiesto 12,7 secondi l'8/12) non sono stati misurati.
- **Ricostruire non vuol dire riprodurre.** Se i dati di MySQL cambiano (ciclo serale, rigenerazione con un altro seme), `dati/` ricreata ha cifre diverse da quelle dell'8/12/2026 riportate qui.
