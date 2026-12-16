# Laboratorio degli scenari estremi

Come usare la cartella [`laboratorio/`](../laboratorio/): prova previsioni e segnalazioni di anomalie su otto situazioni anomale (un negozio chiuso, un picco, un calo, uno scontrino da 20.000 euro...) **su un database di prova**, senza toccare i dati di sviluppo. Serve a capire che cosa il sistema vede, che cosa non vede e quanto rumore c'è già nei giorni normali. Le previsioni sono descritte in [previsioni.md](previsioni.md), i dati in [architettura-e-dati.md](architettura-e-dati.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati). La cronaca dell'esecuzione dell'8/12/2026 è nella guida `fase-13-giorno-3-scenari-estremi.html`.

## 1. Panoramica

### Che cosa fa

```mermaid
flowchart LR
    S["Simulatore dei negozi<br/>POST /imports/sample-files"] --> F["File normali<br/>da-importare"]
    F --> T["scenari.py<br/>modifica o toglie file"]
    T --> I["Import vero<br/>POST /imports/inbox"]
    I --> R["Ricostruzione<br/>POST /forecast/reconstructions"]
    R --> A["Previsioni e anomalie<br/>GET /kpi/forecast e /kpi/anomalies"]
    A --> J[("Un JSON per scenario<br/>dati/lab/risultati")]
```

Il laboratorio è una **seconda copia dell'applicazione** sulla porta 8082, con un database a parte (`retail_analytics_lab`) e una cartella di file a parte (`dati\lab\csv`, accanto al repository e fuori da Git). Lo storico di laboratorio si ferma all'8/11/2026 e ha scala 0,3 (volumi più bassi di quelli di sviluppo). Gli otto scenari lavorano sui giorni 9-16/11: lo script chiede all'applicazione i file normali di quei giorni, li modifica secondo lo scenario, li importa con l'import vero e chiede una ricostruzione con origine 8/11, cioè una previsione fatta solo con i dati fino all'8/11, da confrontare con il consuntivo importato.

### Che cosa c'è nella cartella

| File | A che cosa serve |
|---|---|
| `avvia-lab.ps1` | Avvia l'applicazione di laboratorio (porta 8082, database `retail_analytics_lab`); al primo avvio genera lo storico |
| `scenari.py` | Applica uno scenario, importa, calcola, legge previsioni e anomalie, salva il JSON. Comandi: `elenco`, `esegui <scenario>`, `riepilogo` |
| `test_scenari.py`, `test_formato_import.py` | Prove senza rete delle trasformazioni e del formato dei file (13 prove) |
| `confronto_sviluppo.py` | Lo stesso conteggio del rumore, sui dati di **sviluppo** (porta 8081), per il 9-15/11 |
| `confronto_modello_riferimento.py` | Sulle stesse righe, errore del modello contro quello del riferimento stagionale (sola lettura) |
| `backtest_origini.py` | Lo stesso confronto su più settimane (origini dall'11/10 al 29/11) |

I tre ultimi script non sono scenari: servono a interpretare i risultati del laboratorio con i dati di sviluppo. Leggono soltanto, tranne `confronto_sviluppo.py` e `backtest_origini.py`, che senza `--solo-lettura` chiedono ricostruzioni (sostituiscono solo altre ricostruzioni dei giorni interessati e non toccano le previsioni operative).

### Gli otto scenari

| Scenario | Che cosa fa ai file | Che cosa dovrebbe succedere (dal codice) |
|---|---|---|
| `normale` | Niente: è il controllo | Pochi scostamenti: misura il rumore di base. Va eseguito per primo |
| `chiusura` | Nessun file di MI01 per mercoledì 11/11 | Scostamento -100% per vendite e ingressi di MI01 |
| `picco` | Venerdì 13/11, tutti i negozi: scontrini e ingressi x3 | Scostamento attorno a +200% ovunque |
| `calo` | 9-15/11, tutti i negozi: 40% degli scontrini in meno e ingressi x0,6; poi una seconda ricostruzione con origine 12/11 | Scostamento attorno a -40%, poco oltre la soglia del 35% |
| `conversione` | 9-15/11: ingressi x1,5, scontrini all'80% | Ingressi segnalati, vendite no: le anomalie sono per misura e la conversione non è una misura |
| `isolato` | Un solo scontrino da 20.000 euro a MI01 il 9/11 | Le previsioni dei giorni dopo si alzano; di quanto è il numero da osservare |
| `senza-file` | Nessun file di MI01 per lunedì 16/11 (ultimo giorno), calcolo operativo | Il giorno è incompleto: origine del calcolo al 15/11, righe del 16/11 non confrontate |
| `negozio-nuovo` | **Distruttivo.** Storico di MI01 ridotto a 3 settimane | Con meno di 28 giorni di storia le righe del negozio sono saltate (14 righe), senza ripiego |

### Come si usa

Da PowerShell, dalla radice del repository. Serve l'applicazione già costruita almeno una volta (il JAR è in `esecuzione\`, fuori dal repository), MySQL acceso e Python. Lo script del laboratorio si aspetta MySQL sulla **porta 3310** e nel contenitore `mysql_9`.

```powershell
# 1. Prove senza rete (13 prove)
cd laboratorio
python -m unittest test_scenari test_formato_import -v
cd ..

# 2. Ferma l'applicazione normale: con 8 GB non reggono due applicazioni
.\scripts\windows\ferma-app.ps1

# 3. Una volta sola: crea il database di laboratorio (chiede la password di root, che non si vede mentre la digiti)
docker exec -it mysql_9 mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS retail_analytics_lab CHARACTER SET utf8mb4; GRANT ALL PRIVILEGES ON retail_analytics_lab.* TO 'retail'@'%'; FLUSH PRIVILEGES;"

# 4. Avvia il laboratorio (il primo avvio genera lo storico: non chiuderlo)
.\laboratorio\avvia-lab.ps1
Invoke-RestMethod http://localhost:8082/actuator/health

# 5. Chiave e password solo nel terminale, mai su file
cd laboratorio
$env:RETAIL_API_KEY = Read-Host "Chiave API n8n" -MaskInput
$env:MYSQL_PWD = Read-Host "Password MySQL (utente retail)" -MaskInput

# 6. Gli scenari, prima «normale»
python scenari.py elenco
python scenari.py esegui normale
python scenari.py esegui chiusura
python scenari.py esegui picco
python scenari.py esegui calo
python scenari.py esegui conversione
python scenari.py esegui isolato
python scenari.py esegui senza-file
python scenari.py esegui negozio-nuovo --distruttivo-ok   # per ultimo, facoltativo
python scenari.py riepilogo                               # una riga per scenario

# 7. Rientro: ferma il laboratorio e riavvia l'applicazione normale
cd ..
.\scripts\windows\ferma-app.ps1 -PortaApp 8082
.\scripts\windows\avvia-app.ps1
```

Per un altro negozio degli scenari `chiusura`, `isolato`, `senza-file` e `negozio-nuovo`: `--negozio TO01` (predefinito MI01). Dopo ogni scenario guarda la riga `import:`: se compare «ATTENZIONE: import non pulito», i numeri successivi non sono affidabili.

**Quando non farlo.** Con l'applicazione normale ferma non gira il ciclo serale delle 19:00 ([automazioni-e-report.md](automazioni-e-report.md)): tutta la procedura, rientro compreso, va chiusa prima delle 18:45. L'8/12 il rientro era completato alle 11:54.

I risultati completi stanno in `dati\lab\risultati\<scenario>.json`, fuori dal repository.

### Che cosa è stato osservato (8/12/2026)

Scala 0,3, meteo spento, **tutte le previsioni dal riferimento stagionale** (0 righe su 168 dal modello): il laboratorio ha messo alla prova il riferimento e la logica delle anomalie, non la rete neurale.

| Scenario | Osservato |
|---|---|
| `normale` | 44 righe su 168 (26%) oltre la soglia del 35%: vendite 30 su 84, ingressi 14 su 84. È il rumore di base |
| `chiusura` | Anomalie da 44 a 46: le due nuove sono MI01 l'11/11, vendite e ingressi, a -100% |
| `picco` | Il 13/11 segnalate 24 righe su 24 (nel normale 7); scostamento mediano +273% sulle vendite, non +200% |
| `calo` | 106 anomalie su 168. Con origine 12/11 le previsioni dei giorni 13-15/11 restano identiche: nessun adattamento entro 7 giorni |
| `conversione` | Ingressi segnalati 63 su 84; vendite 38 contro 30 del normale. Il calo di conversione non compare |
| `isolato` | Variazione massima +19,2% su una riga (MI01, vendite del 16/11), oltre il criterio provvisorio del 10% |
| `senza-file` | Origine al 15/11, 0 confronti e 0 anomalie; nell'API delle anomalie non resta traccia del file mancante |
| `negozio-nuovo` | 14 righe saltate, 154 calcolate, MI01 assente dalle previsioni |

Lo stesso conteggio sui dati di sviluppo (porta 8081, con modello e meteo) dà 13 righe su 168 oltre il 35%, contro 44 del laboratorio: il rumore del laboratorio dipende in buona parte da scala 0,3 e storia più corta. Una conseguenza di queste prove riguarda la scelta del modello per le vendite a 7 giorni con meteo: dall'8/12 sera il modello si sceglie solo se vince sia su MAPE sia su WAPE, e nel contratto vendite/con_meteo/h7 la previsione mostrata è ora il riferimento.

## 2. Decisioni e motivi

| Decisione | Motivo |
|---|---|
| Un database e una cartella di file a parte, applicazione sulla porta 8082 | Nessuno scenario può entrare nei dati di sviluppo |
| Lo script rifiuta di lavorare se il nome del database o della cartella non contiene «lab»; rifiuta anche di svuotare cartelle che non lo contengono | Protezione contro un percorso sbagliato passato da riga di comando |
| Ripristino prima di ogni scenario: si cancellano solo le righe dopo l'8/11 (vendite, scontrini, ingressi, previsioni, registro degli import); lo storico resta | Ogni scenario parte dallo stesso stato e si può ripetere |
| Lo scenario `negozio-nuovo` richiede `--distruttivo-ok` e va eseguito per ultimo | Taglia lo storico di un negozio e il ripristino non lo riporta indietro; per ripeterlo serve ricreare il database |
| I file normali vengono dal simulatore dell'applicazione, non da dati scritti a mano | Stesso modello, stessa scala e stesso seme dello storico: i giorni nuovi proseguono la serie senza salti |
| Si modificano solo i file dei negozi fisici | Il negozio online ha un altro canale e non fa parte degli scenari |
| Import vero (non inserimenti SQL) | Si provano anche le regole dell'import: EAN, quantità, prezzo massimo, anti-duplicato |
| Ricostruzione con origine fissa, non calcolo operativo | Le ricostruzioni sostituiscono solo altre ricostruzioni dei giorni interessati e non toccano le previsioni operative; l'unica eccezione è `senza-file`, che verifica proprio il calcolo operativo |
| Calcolo automatico dopo l'import e meteo spenti nel laboratorio | Prove ripetibili, senza dipendere da Open-Meteo; il costo è che non si prova la variante con meteo |
| Chiave API e password MySQL solo in variabili d'ambiente del terminale | Nessun segreto nel repository né nei JSON ([sicurezza.md](sicurezza.md)) |
| Solo libreria standard di Python | Nessun ambiente da installare per i test |
| Le impostazioni del laboratorio passano come argomenti del comando `java`, non come variabili d'ambiente | Un successivo `avvia-app.ps1` nello stesso terminale riparte sul database normale |
| `avvia-lab.ps1` rifiuta di partire se la porta 8081 è occupata (si forza con `-Forza`) | 8 GB di memoria non bastano per due applicazioni |

## 3. Come si verifica

- **Prove senza rete**: `python -m unittest test_scenari test_formato_import -v` esegue 13 prove (11 sulle trasformazioni, 2 sul formato dei file, che ricostruisce in Python le regole dell'import: non è il codice vero dell'import). Il 15/12/2026 sono tutte riuscite; le 2 sul formato usano i file già importati in `dati\csv\importati` (percorso modificabile con la variabile `RETAIL_CSV_REALI`).
- **Elenco degli scenari**: `python scenari.py elenco` stampa gli otto scenari e segna quello distruttivo.
- **Nessuno scenario nei dati di sviluppo**: prima di fermare l'applicazione normale e dopo il rientro si esegue la stessa interrogazione sul database di sviluppo; i numeri devono essere identici. L'8/12/2026: 23.644 righe, 750.056,66 euro, 391 file importati, prima e dopo.

```powershell
docker exec -i -e MYSQL_PWD mysql_9 mysql -uretail retail_analytics -e "SELECT COUNT(*) AS righe, ROUND(SUM(amount),2) AS importo FROM sale WHERE sale_date BETWEEN '2026-11-09' AND '2026-11-16'; SELECT COUNT(*) AS file_importati FROM import_batch;"
```

- **Salute dell'applicazione normale al rientro**: `Invoke-RestMethod http://localhost:8081/actuator/health` deve rispondere `UP`.
- **Lettura dei risultati**: ogni scenario si legge rispetto al rumore di `normale`, non rispetto a zero; `python scenari.py riepilogo` stampa la tabella con una riga per scenario.

## 4. Limiti dichiarati

- **Le previsioni provate sono del riferimento stagionale, non della rete.** Con il meteo spento il contratto che sceglie il modello non viene mai candidato; il comportamento della rete negli scenari non è stato provato.
- **Scala 0,3 e un solo periodo.** L'ipotesi che le percentuali siano comparabili con quelle di sviluppo è confermata solo in parte (rumore 26% contro 7,7%); una sola origine (8/11) e un solo negozio per gli scenari locali.
- **Il rumore di base è alto.** Una singola segnalazione vale poco; picco e chiusura si vedono, il calo del 40% si vede solo in massa.
- **Nessun adattamento entro 7 giorni.** La ricostruzione da un'origine più tarda dà le stesse previsioni (orizzonte sempre 7, media di scala e ritardi fermi a 7 giorni prima del giorno previsto).
- **Difetto noto, non corretto: lo scontrino isolato.** Un solo scontrino da 20.000 euro sposta di +19,2% la previsione di un giorno; dal codice l'effetto dura fino a circa quattro settimane (dedotto, non misurato). Rimedi da valutare: media troncata o mediana, tetto per scontrino.
- **File mancante invisibile.** Un file mancante rende «futuro» il giorno per tutti i negozi e nell'API delle anomalie non resta traccia.
- **Conversione non misurata.** Le anomalie sono per misura; un calo della conversione senza un calo delle singole misure non viene segnalato.
- **Procedura legata a una configurazione.** Presuppone MySQL sulla porta 3310 e nel contenitore `mysql_9`; con il MySQL di `compose.yaml` (porta 3311) non è stata provata.
- **Lo scenario distruttivo non si ripete.** Per ripeterlo bisogna eliminare e ricreare il database di laboratorio (`DROP DATABASE retail_analytics_lab`, come root).
- **Non è parte della verifica automatica del progetto.** Le prove senza rete si lanciano a mano; gli scenari richiedono applicazione, database e chiave API.
- **Questa pagina non è stata verificata rieseguendo gli scenari.** Le 13 prove senza rete sono state rieseguite il 15/12/2026; i risultati degli scenari sono quelli dell'8/12/2026 riportati dalla guida della fase 13.
