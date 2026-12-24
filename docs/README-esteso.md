# Retail Analytics · versione estesa

> **Questa è la versione estesa del README**: installazione, configurazione, API, ciclo serale, sicurezza e il resto.
> La presentazione breve del progetto è nel [README](../README.md); le pagine di approfondimento sono in questa cartella.

![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1.2-6DB33F?logo=springboot&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-9-4479A1?logo=mysql&logoColor=white)
![Flyway](https://img.shields.io/badge/Flyway-migrazioni-CC0200?logo=flyway&logoColor=white)
![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)
![Vite](https://img.shields.io/badge/Vite-8-646CFF?logo=vite&logoColor=white)
![Power BI](https://img.shields.io/badge/Power_BI-viste_a_stella-F2C811)
![Spring AI](https://img.shields.io/badge/Spring_AI-2.0-6DB33F?logo=spring&logoColor=white)
![Testcontainers](https://img.shields.io/badge/test-JUnit_%7C_MockMvc_%7C_Testcontainers-555555)
![License](https://img.shields.io/badge/licenza-MIT-blue)

**[Sito del progetto](https://Auticad.github.io/retail-analytics-omnichannel/)**: descrizione, schermate e
pagine di documentazione.

Applicazione full-stack per l'analisi delle vendite di una rete di negozi: backend Spring Boot con API REST,
due front-end (Thymeleaf lato server e React lato client) e un modello a stella pronto per Power BI.
Le tre interfacce leggono gli stessi calcoli, quindi i numeri coincidono per costruzione.

> **Abstract (EN).** Full-stack retail sales analytics application. A Spring Boot 4 / Java 21 backend exposes
> a documented REST API (OpenAPI) over a MySQL database whose schema and sample data (about 35,000 sales rows;
> about 1.8 million with the optional data generator) are managed by Flyway. The same services feed a server-side Thymeleaf UI, a React + Vite single-page app
> with store management and a KPI dashboard, and Power BI through read-only star-schema views or the KPI
> endpoints. Errors follow RFC 9457 (ProblemDetail); tests cover unit, web-slice and Testcontainers
> integration levels. A static showcase with screenshots and the documentation pages is published on
> GitHub Pages. A KPI assistant built with Spring AI and OpenAI answers questions through
> read-only tool calling on the same KPI services, and writes a nightly comment whose figures are checked
> against the computed facts; it needs the `OPENAI_API_KEY` environment variable, without which everything
> else keeps working. Documentation below is in Italian.

---

## Indice

1. [Funzionalità](#funzionalità)
2. [Architettura](#architettura)
3. [Stack tecnologico](#stack-tecnologico)
4. [Modello dati](#modello-dati)
5. [Prerequisiti](#prerequisiti)
6. [Installazione](#installazione)
7. [Avvio](#avvio)
8. [Indirizzi dell'applicazione](#indirizzi-dellapplicazione)
9. [API REST](#api-rest)
10. [Front-end](#front-end)
11. [Sito su GitHub Pages e demo locale](#sito-su-github-pages-e-demo-locale)
12. [Power BI](#power-bi)
13. [File dei negozi](#file-dei-negozi)
14. [Ciclo serale](#ciclo-serale)
15. [Configurazione](#configurazione)
16. [Sicurezza](#sicurezza)
17. [Previsioni con TensorFlow](#previsioni-con-tensorflow)
18. [Documentazione di approfondimento](#documentazione-di-approfondimento)
19. [Test](#test)
20. [Struttura del repository](#struttura-del-repository)
21. [Scelte progettuali](#scelte-progettuali)
22. [Limiti noti e sviluppi futuri](#limiti-noti-e-sviluppi-futuri)
23. [Licenza](#licenza)
24. [Autore e contatti](#autore-e-contatti)

---

## Funzionalità

| Area      | Cosa fa                                                                                                                                                            |
| --------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Negozi    | Elenco filtrabile per distretto, creazione, modifica, eliminazione. Codice univoco; un negozio con vendite non si elimina, si disattiva                            |
| Vendite   | Elenco paginato per periodo e negozio; registrazione con prezzo di listino o scontato. Rifiutate le vendite future, precedenti all'apertura o su negozi non attivi |
| KPI       | Fatturato, margine e margine %, pezzi, valore medio riga; andamento mensile con obiettivo; classifiche per negozio, distretto, categoria e prodotto                |
| Dashboard | Thymeleaf su `/`, React su `http://localhost:5173/app/`, entrambe con filtro per periodo                                                                                |
| Power BI  | Viste `v_dim_*` e `v_fact_*` per un modello a stella, utente MySQL di sola lettura, query M e misure DAX pronte                                                    |
| Import    | File serali dei negozi (vendite, ingressi, funnel online) caricati da API o da cartella, con anti-duplicato, scarti motivati e registro degli import             |
| Previsioni | Vendite e ingressi dei prossimi 28 giorni per negozio (TensorFlow Serving o riferimento stagionale), meteo previsto Open-Meteo, grafico previsto/consuntivo e scostamenti anomali |
| Ciclo     | Ogni sera alle 19:00 n8n importa i file del giorno prima, aggiorna il modello Power BI tramite API e invia l'esito su Telegram; poi la sintesi del giorno con il commento arriva su Telegram e per email |
| Assistente | Domande in italiano (solo manager) con tool calling in sola lettura su Spring AI con OpenAI o Anthropic (a scelta), in due modalità: **Solo KPI**, risposte brevi sui dati, ed **Esteso**, consulente di retail analytics che legge anche vendite per taglia, giacenze settimanali e resi, propone riassortimenti, sconti e analisi, analizza il canale online di riferimento TheLook (funnel per fonte di traffico, clienti per età, genere e paese, resi e annullamenti) e indica i dati che mancano. In entrambe i numeri della catena vengono solo dagli strumenti. Commento serale del giorno su Telegram, con controllo automatico dei numeri. Richiede la variabile `OPENAI_API_KEY` |
| Dati grezzi | Pagina per MANAGER e ADMIN con le prime 50 o 100 righe di ogni tabella dell'applicazione e dello schema `thelook`, ordinate per chiave, con tipo e quota di valori vuoti per colonna, come l'anteprima di Power Query. Al manager i dati personali (email, nomi, indirizzi, CAP, IP, coordinate dei clienti) arrivano già mascherati dal server |
| Qualità   | Validazione dichiarativa, errori in formato ProblemDetail, documentazione OpenAPI, test su tre livelli                                                             |

Senza un periodo esplicito, i KPI usano gli ultimi 12 mesi che terminano con l'ultima vendita registrata,
così le dashboard non restano vuote quando i dati non arrivano fino a oggi.

Il campo «Data e ora della vendita» (`businessDateTime` nell'API) serve a simulare giorni precedenti per demo e test: non è una funzione fiscale, perché in un sistema di cassa reale una vendita non si retrodata.

---

## Architettura

```mermaid
flowchart LR
    subgraph Client
        R["React SPA<br/>Vite :5173"]
        T["Browser<br/>pagine Thymeleaf"]
        P["Power BI Desktop"]
    end

    subgraph App["Spring Boot :8081"]
        API["api/<br/>REST /api/v1"]
        WEB["web/<br/>controller MVC"]
        SVC["service/<br/>regole e transazioni"]
        REPO["repository/<br/>Spring Data JPA + JdbcClient"]
    end

    DB[("MySQL<br/>retail_analytics<br/>schema Flyway")]

    TFS["TensorFlow Serving :8501<br/>modelli di ml/modelli"]
    OM["Open-Meteo<br/>meteo previsto"]

    SVC -- "previsioni (fase 13)" --> TFS
    SVC --> OM
    R -- "proxy /api" --> API
    T --> WEB
    P -- "connettore Web<br/>/api/v1/kpi" --> API
    P -- "utente retail_bi<br/>viste v_dim / v_fact" --> DB
    API --> SVC
    WEB --> SVC
    SVC --> REPO
    REPO --> DB
```

| Strato             | Pacchetto     | Responsabilità                                                                                         |
| ------------------ | ------------- | ------------------------------------------------------------------------------------------------------ |
| Presentazione REST | `api/`        | Controller `@RestController`, DTO in ingresso e in uscita, traduzione delle eccezioni in ProblemDetail |
| Presentazione HTML | `web/`        | Controller MVC e form per le pagine Thymeleaf                                                          |
| Servizi            | `service/`    | Regole di business, transazioni, eccezioni applicative (`NotFoundException`, `ConflictException`)      |
| Accesso ai dati    | `repository/` | Spring Data JPA per il CRUD, SQL esplicito con `JdbcClient` per le query di reporting                  |
| Dominio            | `domain/`     | Entità JPA                                                                                             |
| Contratti          | `dto/`        | Record Java con le regole di validazione                                                               |

---

## Stack tecnologico

| Ambito                | Tecnologia                                                                      |
| --------------------- | ------------------------------------------------------------------------------- |
| Linguaggio e build    | Java 21, Maven 3.9 (wrapper `mvnw` incluso)                                     |
| Framework             | Spring Boot 4.1.2: Web MVC, Data JPA, Validation, Thymeleaf, Actuator, DevTools |
| Database              | MySQL 9 in sviluppo, nei test e nello stack Docker Compose                     |
| Migrazioni            | Flyway (`spring-boot-starter-flyway`, `flyway-mysql`)                           |
| Documentazione API    | springdoc-openapi 3.2.0 (Swagger UI)                                            |
| Front-end server-side | Thymeleaf, Tabler (webjar `org.webjars.npm:tabler__core`)                       |
| Front-end client-side | React 19, Vite 8, Recharts 3, Tabler (`@tabler/core`, `@tabler/icons-react`), Oxlint |
| Test                  | JUnit 5, Mockito, MockMvc, Testcontainers (`mysql:9`)                           |
| Container             | Dockerfile multi-stage (build Maven, esecuzione su JRE 21), Docker Compose      |
| Analisi               | Power BI Desktop: query M e misure DAX nella cartella `powerbi/`                |

---

## Modello dati

### Tabelle operative

| Tabella          | Contenuto                                                                        |
| ---------------- | -------------------------------------------------------------------------------- |
| `district`       | Distretti commerciali con responsabile                                           |
| `store`          | Negozi: codice, città, provincia, distretto, superficie, data di apertura, stato |
| `category`       | Categorie merceologiche                                                          |
| `product`        | Prodotti con SKU, categoria, prezzo di listino e costo unitario                  |
| `sale`           | Righe di vendita: data, negozio, prodotto, quantità, prezzo, importo, costo      |
| `import_batch`   | Registro degli import dei file dei negozi: file, esito, contatori, durata        |
| `import_rejection` | Righe scartate durante l'import, con numero di riga e motivo                   |
| `stock_snapshot` | Giacenza del lunedì per negozio e variante (taglia e colore), ultime 13 settimane (fase 11-bis) |
| `sales_return`   | Resi: riga di vendita, data, canale, variante, importo e motivo (taglia, difetto, ripensamento) |
| `monthly_target` | Obiettivo di fatturato per negozio e mese                                        |
| `weather_daily`  | Meteo giornaliero per provincia: storico sintetico e dati Open-Meteo, con la fonte (fase 13) |
| `forecast`, `forecast_run` | Previsto, consuntivo e scostamento per negozio, giorno e misura; registro dei calcoli (fase 13) |
| `dim_date`       | Calendario 2025–2026 con anno, trimestre, mese, giorno della settimana, weekend  |

### Viste per l'analisi (schema a stella)

```
                    v_dim_date
                        │ date_key
v_dim_store ────── v_fact_sales ────── v_dim_product
   store_key                              product_key
        └───────── v_fact_target ───── v_dim_date
```

Le dimensioni appiattiscono le tabelle normalizzate (ad esempio `v_dim_store` include nome e responsabile del
distretto); `v_fact_sales` espone anche `margin_amount`.

### Dati di esempio

Al primo avvio Flyway esegue le migrazioni `V1`–`V4` e carica dati di esempio: 3 distretti, 12 negozi,
6 categorie, 24 prodotti, obiettivi mensili e circa 35.000 righe di vendita (35.180, ricalcolate replicando la
migrazione `V3`) dal 2025-01-01 al 2026-10-31. Con il profilo `dev`, che è quello predefinito, il generatore
(`retail.generator.enabled=true`) sostituisce il campione con un catalogo di circa 2.500 articoli e con lo storico generato: circa 1,8 milioni di righe di
vendita (1.844.841 l'8/12/2026), che crescono con l'import serale.
Le vendite sono generate in modo deterministico (CRC32 come generatore pseudo-casuale), quindi ogni
installazione e ogni test ottengono esattamente le stesse righe.

**Giacenze e resi (fase 11-bis).** I negozi non inviano giacenze né resi: l'applicazione li ricava dalle vendite
registrate (classe `DatiAssortimento`), all'avvio e ogni mattina alle 5:30. Sono dati simulati ma coerenti con le
vendite: la giacenza del lunedì vale da 5 a 10 settimane di vendita media, con eccedenze sulle taglie estreme e sugli
articoli fuori stagione e rotture periodiche sulle taglie centrali; i resi sono circa l'1% dei pezzi in negozio e il
2% online. Il calcolo è deterministico (CRC32) e nessun KPI esistente, vista di Power BI o commento serale li legge:
li usano solo gli strumenti della modalità Esteso dell'assistente. Dopo la migrazione `V9` il primo calcolo richiede
circa un minuto e gira in un thread a parte: l'applicazione risponde subito, e le giacenze sono pronte alla riga di log
`Giacenze e resi: ... settimane aggiunte`.

---

## Prerequisiti

| Strumento        | Versione                             | Serve per                                                        |
| ---------------- | ------------------------------------ | ---------------------------------------------------------------- |
| JDK              | 21                                   | backend (variabile `JAVA_HOME` impostata)                        |
| Docker Desktop   | recente                              | MySQL in container e test di integrazione                        |
| Node.js          | 20.19+ oppure 22.12+                 | front-end React                                                  |
| Git              | recente                              | clonare il repository                                            |
| IDE              | VS Code (consigliato) oppure Eclipse | sviluppo                                                         |
| Power BI Desktop | facoltativo                          | report; per il connettore MySQL serve Oracle MySQL Connector/NET |
| Chiave API OpenAI | facoltativa, a pagamento            | assistente KPI (fase 11): variabile d'ambiente `OPENAI_API_KEY`, vedi [3 bis](#3-bis-chiave-openai-per-lassistente-kpi) |

Maven non va installato: il wrapper `mvnw` / `mvnw.cmd` scarica la versione corretta.

---

## Installazione

### 1. Clonare il repository

```powershell
git clone https://github.com/Auticad/retail-analytics-omnichannel.git
cd retail-analytics-omnichannel
```

### 2. Preparare il database

L'applicazione ha bisogno di un server MySQL. Le due strade seguenti usano **due server diversi**, ognuno con
i propri dati: non è lo stesso database esposto su due porte.

|                               | A. Container MySQL già esistente             | B. MySQL dedicato di Docker Compose                     |
| ----------------------------- | -------------------------------------------- | ------------------------------------------------------- |
| Chi lo crea                   | Tu, una volta, con `docker run`              | `docker compose up -d db`, dal file `compose.yaml`      |
| Nome del container            | `<NOME_CONTAINER_MYSQL>`                     | `retail-analytics-db`                                   |
| Immagine                      | quella scelta da te (in sviluppo `mysql:9`)  | `mysql:9`                                               |
| Porta sul PC                  | `3310`                                       | `3311`                                                  |
| Porta usata dall'applicazione | `3310`, valore predefinito: nessuna modifica | `3311`: va indicata con `DB_PORT`                       |
| Database e utenti             | Da creare con lo script `db/init`            | Creati dal container al primo avvio, tranne `retail_bi` |

Le porte sono diverse perché i due server possano convivere sullo stesso PC: due container non possono
pubblicare la stessa porta. All'interno di ogni container MySQL ascolta sempre sulla 3306; il numero
3310 o 3311 è solo la porta del PC che inoltra verso quella 3306. L'applicazione si collega al server
indicato da `DB_PORT`, quindi con la strada B, senza `DB_PORT=3311`, si collegherebbe al server sbagliato
o a nessun server.

**A. Un container MySQL che hai già.** Esegui una volta lo script che crea il database, l'utente
applicativo e l'utente di sola lettura per Power BI:

```powershell
Get-Content db\init\01-create-database.sql | docker exec -i <NOME_CONTAINER_MYSQL> mysql -uroot -p<PASSWORD_ROOT_MYSQL>
```

**B. Il MySQL dedicato di Docker Compose**, utile se non hai già un container MySQL. Il container crea da
solo database e utente applicativo:

```powershell
Copy-Item .env.example .env    # poi compila i valori obbligatori (vedi sotto)
docker compose up -d db
$env:DB_PORT = "3311"          # nel terminale da cui avvii il backend
```

Il file `.env` (escluso da Git) contiene le password e i segreti: `compose.yaml` si ferma con un messaggio che
nomina la variabile se `MYSQL_ROOT_PASSWORD`, `DB_PASSWORD`, `PAYMENT_SECRET` o `POS_SECRET` sono vuote.
Il file spiega ogni voce; `DB_PASSWORD` è la password dell'utente applicativo del database.

L'avvio unico da VS Code descritto più avanti presuppone la strada A; con la strada B imposta `DB_PORT=3311`
nelle variabili d'ambiente di Windows oppure avvia il backend a mano.

Con la strada B l'utente `retail_bi` per Power BI non esiste: se ti serve, esegui anche lo script del punto A
sul container `retail-analytics-db`.

Le tabelle non vanno create a mano: le crea Flyway al primo avvio dell'applicazione.

**Memoria di MySQL.** Con i dati generati (la misura di 600 MB fra dati e indici è di quando le righe di vendita erano circa 1,6 milioni; l'8/12/2026 erano 1,8 milioni)
la cache predefinita di InnoDB, 128 MB, non basta: le query della dashboard rileggono dal disco a ogni
apertura. Con la strada B il valore è già impostato a 1 GB in `compose.yaml`; con la strada A impostalo una
volta, senza riavviare il container:

```powershell
docker exec -it <NOME_CONTAINER_MYSQL> mysql -uroot -p -e "SET PERSIST innodb_buffer_pool_size = 1073741824; SELECT @@innodb_buffer_pool_size/1024/1024 AS cache_mb;"
```

`SET PERSIST` salva il valore nella cartella dei dati del container, quindi resta valido anche dopo un riavvio.

### 3. Credenziali di accesso

Dalla fase 7 l'applicazione richiede l'accesso. Password e chiavi tecniche non stanno nel repository: si
scrivono in un file locale escluso da Git.

```powershell
Copy-Item config\local-secrets.example.properties config\local-secrets.properties
notepad config\local-secrets.properties
```

Nel file imposta le password di `admin`, `manager` e `cassa` e le chiavi tecniche di `powerbi`, `n8n` e `demo`.
Una chiave casuale di 64 caratteri si genera così:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); -join ($b | % { $_.ToString('x2') })
```

All'avvio il log elenca gli utenti e le chiavi attivi. Un valore mancante disattiva quell'utente o quella chiave,
senza bloccare l'applicazione.

Le tre password devono essere **diverse** e lunghe almeno 16 caratteri. Nel file conviene scrivere solo l'hash
bcrypt, così il file non contiene password utilizzabili. La riga pronta da incollare si genera con un comando del
progetto, che chiede la password due volte senza mostrarla e usa lo stesso encoder dell'applicazione:

```powershell
.\mvnw.cmd -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.HashPassword" "-Dexec.args=admin"
# stampa: retail.security.users.admin={bcrypt}$2a$10$...
```

I segreti dei pagamenti (`PAYMENT_SECRET` per la carta, `POS_SECRET` per il terminale POS) e la password del database
(`DB_PASSWORD`) sono variabili d'ambiente, perché li leggono anche i container di `compose.yaml`. Se restano ai valori predefiniti del repository,
l'applicazione parte solo con i profili `dev` e `test`, scrivendo un avviso nel log (vedi [Sicurezza](#sicurezza)).

### 3 bis. Chiave OpenAI per l'assistente KPI

L'assistente KPI usa un modello OpenAI (predefinito `gpt-6-luna`, con `reasoning-effort=none`) e legge la chiave **solo** dalla variabile
d'ambiente `OPENAI_API_KEY`: la chiave non va scritta in nessun file del progetto, nemmeno in
`config/local-secrets.properties`.

| Senza `OPENAI_API_KEY`                                                                  | Con `OPENAI_API_KEY`                                   |
| --------------------------------------------------------------------------------------- | ------------------------------------------------------ |
| L'applicazione parte e tutto il resto funziona: dashboard, cassa, import, Power BI, ciclo serale | Come a sinistra, più l'assistente                       |
| `POST /api/v1/assistant/ask` e la pagina Assistente rispondono `503` "Assistente non disponibile" | Risposte del modello con gli strumenti usati            |
| `GET /api/v1/assistant/daily-summary` restituisce un commento a testo fisso (`source: TESTO_FISSO`) | Commento scritto dal modello (`source: AI`), con i numeri verificati |
| Nel log: `Assistente KPI non attivo: manca la variabile d'ambiente OPENAI_API_KEY`         | Nel log: `Assistente KPI attivo: fornitore openai, modello gpt-6-luna, chiave presente` |

1. Su `platform.openai.com` crea un progetto, imposta un **limite di spesa mensile** basso e crea una chiave
   (inizia con `sk-`).
2. Salvala nelle variabili d'ambiente del tuo utente Windows, in un PowerShell normale:

   ```powershell
   [Environment]::SetEnvironmentVariable('OPENAI_API_KEY', 'sk-proj-...', 'User')
   ```

3. Apri un PowerShell **nuovo** e verifica, senza mostrare la chiave intera:

   ```powershell
   $env:OPENAI_API_KEY.Substring(0, 8)
   ```

4. Riavvia ciò che deve vederla: Eclipse o VS Code, e l'applicazione (`ferma-app.ps1`, poi `avvia-app.ps1` da
   un PowerShell nuovo). L'operazione pianificata la legge da sola al successivo accesso a Windows.

**Alternativa: Anthropic (Claude).** Il fornitore si sceglie con la variabile `RETAIL_AI_PROVIDER` (`openai`, predefinito, oppure `anthropic`) e la chiave Anthropic si legge solo da `RETAIL_ANTHROPIC_API_KEY`: stessa regola di OpenAI, variabile d'ambiente dell'utente e mai un file. Il modello predefinito è `claude-sonnet-5-5`. Non usare la variabile `ANTHROPIC_API_KEY`: Claude Code la userebbe al posto dell'abbonamento. Dettagli in [docs/assistente.md](assistente.md).

I test non chiamano mai OpenAI: `src/test/resources/application-test.properties` imposta una chiave finta,
quindi `verify` resta gratuito anche con la variabile impostata. Tetti di spesa nell'applicazione:
`retail.assistant.max-calls-per-day` (100) e cache del commento per giorno; per ruotare la chiave ripeti il
passo 2, riavvia e revoca la vecchia.

### 4. Installare le dipendenze del front-end

```powershell
cd frontend
npm install
cd ..
```

---

## Avvio

### A. Avvio unico da VS Code

Con un solo task VS Code avvia Docker Desktop se non è attivo, avvia il container MySQL, attende che il
database risponda e poi lancia in parallelo backend e front-end, ciascuno nel proprio terminale.

La cartella `.vscode/` è esclusa da Git (`.gitignore`), perché contiene impostazioni della singola macchina.
I due file vanno quindi creati nel proprio clone.

1. Apri in VS Code la cartella del repository (quella che contiene `pom.xml`) e installa l'estensione
   **Extension Pack for Java**.
2. Crea `.vscode/avvia-docker-mysql.ps1` e sostituisci `<NOME_CONTAINER_MYSQL>` con il nome del tuo container
   (`docker ps -a` per vederlo).

<details>
<summary><code>.vscode/avvia-docker-mysql.ps1</code></summary>

```powershell
# Avvia Docker Desktop (se non e' gia' attivo) e il container MySQL del progetto.
# Usato dal task "MySQL" di .vscode/tasks.json.

$container     = '<NOME_CONTAINER_MYSQL>'
$dockerDesktop = Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe'

# 1. Docker Engine raggiungibile?
docker info *> $null
if ($LASTEXITCODE -ne 0) {
    if (-not (Test-Path $dockerDesktop)) {
        Write-Error "Docker Desktop non trovato in: $dockerDesktop"
        exit 1
    }
    Write-Host 'Docker non attivo: avvio Docker Desktop...'
    Start-Process $dockerDesktop
    $limite = (Get-Date).AddMinutes(3)
    do {
        Start-Sleep -Seconds 3
        docker info *> $null
    } while ($LASTEXITCODE -ne 0 -and (Get-Date) -lt $limite)
    if ($LASTEXITCODE -ne 0) {
        Write-Error 'Docker non risulta pronto dopo 3 minuti.'
        exit 1
    }
}
Write-Host 'Docker pronto.'

# 2. Container MySQL (docker start non fa nulla se e' gia' in esecuzione)
docker start $container | Out-Null
if ($LASTEXITCODE -ne 0) {
    Write-Error "Impossibile avviare il container $container (esiste? docker ps -a)"
    exit 1
}

# 3. Attesa che MySQL accetti connessioni (ping restituisce 0 se il server e' attivo)
$limite = (Get-Date).AddMinutes(1)
do {
    Start-Sleep -Seconds 2
    docker exec $container mysqladmin ping --silent *> $null
} while ($LASTEXITCODE -ne 0 -and (Get-Date) -lt $limite)

if ($LASTEXITCODE -eq 0) {
    Write-Host "MySQL pronto nel container $container."
} else {
    Write-Warning 'MySQL non risponde ancora: il backend potrebbe fallire al primo avvio.'
}
```

</details>

3. Crea `.vscode/tasks.json`:

<details>
<summary><code>.vscode/tasks.json</code></summary>

```jsonc
{
  // Terminal > Run Task > "Avvia retail-analytics"
  // Ordine: Docker + MySQL, poi backend (8081) e front-end (5173) in parallelo.
  "version": "2.0.0",
  "tasks": [
    {
      "label": "MySQL",
      "type": "process",
      "command": "powershell.exe",
      "args": [
        "-NoProfile",
        "-ExecutionPolicy",
        "Bypass",
        "-File",
        "${workspaceFolder}\\.vscode\\avvia-docker-mysql.ps1",
      ],
      "problemMatcher": [],
    },
    {
      "label": "Backend",
      "type": "shell",
      "command": ".\\mvnw.cmd spring-boot:run",
      "isBackground": true,
      "presentation": { "panel": "dedicated" },
      "problemMatcher": [],
    },
    {
      "label": "Frontend",
      "type": "shell",
      "command": "if (-not (Test-Path node_modules)) { npm install }; npm run dev",
      "options": { "cwd": "${workspaceFolder}\\frontend" },
      "isBackground": true,
      "presentation": { "panel": "dedicated" },
      "problemMatcher": [],
    },
    {
      "label": "Backend e Frontend",
      "dependsOrder": "parallel",
      "dependsOn": ["Backend", "Frontend"],
      "problemMatcher": [],
    },
    {
      "label": "Avvia retail-analytics",
      "dependsOrder": "sequence",
      "dependsOn": ["MySQL", "Backend e Frontend"],
      "problemMatcher": [],
    },
  ],
}
```

</details>

4. Avvia con _Terminal → Run Task → Avvia retail-analytics_. Il backend è pronto quando nel suo terminale
   compare `Started RetailAnalyticsApplication` (10–20 secondi); il front-end in pochi secondi.
5. Per fermare tutto: <kbd>Ctrl</kbd>+<kbd>C</kbd> in ciascun terminale. Il container MySQL resta attivo;
   si ferma con `docker stop <NOME_CONTAINER_MYSQL>`.

> Lo script cerca Docker Desktop nel percorso di installazione predefinito. In alternativa si può impostare
> Docker Desktop perché parta all'accesso a Windows (_Settings → General → Start Docker Desktop when you sign in_).

### B. Avvio manuale

Con il container MySQL attivo, in due terminali separati:

```powershell
# terminale 1: backend
.\mvnw.cmd spring-boot:run

# terminale 2: front-end React
cd frontend
npm run dev
```

In Eclipse: _File → Import → Existing Maven Projects_, poi _Run As → Spring Boot App_ (o _Java Application_)
sulla classe `RetailAnalyticsApplication`. Non avviare l'applicazione da due IDE insieme: la seconda istanza
si ferma con `Port 8081 was already in use`.

### C. Tutto in container

Database e applicazione containerizzata, senza JDK sulla macchina:

```powershell
Copy-Item .env.example .env    # una volta; compila i valori obbligatori e le tre password degli utenti
docker compose --profile app up -d --build
```

Nel file `.env` imposta anche `RETAIL_SECURITY_USERS_ADMIN`, `RETAIL_SECURITY_USERS_MANAGER` e
`RETAIL_SECURITY_USERS_CASSA`: senza una password l'utente resta spento e non si può entrare nelle pagine
riservate. Con il profilo predefinito `dev` l'applicazione genera i dati di esempio al primo avvio.

L'applicazione risponde su `http://localhost:8081`, con il front-end React già incluso su
`http://localhost:8081/app/` (vedi D).

### D. JAR unico

Un solo file contiene API, pagine Thymeleaf e app React. Maven scarica una versione fissa di Node, esegue
`npm ci` e `npm run build` e copia `frontend/dist` nel JAR, sotto `static/app`:

```powershell
.\mvnw.cmd -DskipTests package
$env:PAYMENT_RETURN_URL = "http://localhost:8081/app/shop/esito"   # ritorno dal simulatore di pagamento
java -jar target\retail-analytics-0.1.0-SNAPSHOT.jar
```

Prima del `package` chiudi `npm run dev`: `npm ci` ricrea `frontend/node_modules`. Per compilare solo il
backend: `.\mvnw.cmd -DskipTests -Dskip.installnodenpm -Dskip.npm package`.

---

## Indirizzi dell'applicazione

| Indirizzo                             | Contenuto                                  |
| ------------------------------------- | ------------------------------------------ |
| http://localhost:8081/login           | Accesso (fase 7)                           |
| http://localhost:8081/                | Dashboard Thymeleaf                        |
| http://localhost:8081/stores          | Gestione negozi (Thymeleaf)                |
| http://localhost:8081/sales           | Elenco e registrazione vendite (Thymeleaf) |
| http://localhost:8081/swagger-ui.html | Documentazione interattiva delle API       |
| http://localhost:8081/v3/api-docs     | Specifica OpenAPI in JSON                  |
| http://localhost:8081/actuator/health | Stato dell'applicazione                    |
| http://localhost:8081/app/            | Front-end React incluso nel JAR (fase 6)   |
| http://localhost:8081/app/assistente  | Assistente KPI, solo `manager` (fase 11)   |
| http://localhost:5173/app/            | Front-end React in sviluppo (`npm run dev`) |

---

## API REST

Tutti gli endpoint sono sotto `/api/v1`. I parametri `from` e `to` usano il formato `yyyy-MM-dd` e sono
facoltativi.

### Accesso e ruoli

| Chi                             | Come si autentica                                         | Cosa può fare                                                       |
| ------------------------------- | --------------------------------------------------------- | ------------------------------------------------------------------- |
| Pubblico                        | Nessuna credenziale                                       | Catalogo, negozio online, eventi del funnel, notifica di pagamento firmata |
| `cassa` (ruolo CASSA)           | Login su `/login`, sessione e token CSRF                  | Vendite in negozio, elenco negozi                                   |
| `manager` (ruolo MANAGER)       | Login                                                     | Come CASSA, più dashboard, KPI, assistente KPI, registro degli import e documentazione delle API |
| `admin` (ruolo ADMIN)           | Login                                                     | Tutto, compresa l'anagrafica dei negozi e l'import dei file, tranne l'assistente KPI (riservato al manager) |
| Power BI, script della demo     | Chiave tecnica: intestazione `X-API-Key` o `api_key` (solo GET) | Lettura di KPI e negozi                                       |
| n8n                             | Chiave tecnica                                            | Lettura, commento del giorno, simulatore e import dei file dei negozi |

Senza credenziali le API rispondono `401`, con un ruolo non sufficiente `403`, sempre in formato
`problem+json`. Le scritture dal browser richiedono il token CSRF: il front-end lo legge dal cookie
`XSRF-TOKEN` e lo rimanda nell'intestazione `X-XSRF-TOKEN`.

| Metodo | Endpoint                                | Descrizione                                                    | Esiti principali           |
| ------ | --------------------------------------- | -------------------------------------------------------------- | -------------------------- |
| GET    | `/me`                                   | Utente collegato e ruoli (pubblico: `authenticated: false`)    | 200                        |
| GET    | `/districts`                            | Distretti                                                      | 200                        |
| GET    | `/products`                             | Prodotti con categoria, listino e costo                        | 200                        |
| GET    | `/shop/provinces`                       | Sigle delle province accettate nell'indirizzo (pubblico)       | 200                        |
| GET    | `/stores?districtId=`                   | Negozi, filtrabili per distretto                               | 200                        |
| GET    | `/stores/{id}`                          | Dettaglio negozio                                              | 200, 404                   |
| POST   | `/stores`                               | Crea un negozio                                                | 201 + `Location`, 400, 409 |
| PUT    | `/stores/{id}`                          | Modifica un negozio                                            | 200, 400, 404, 409         |
| DELETE | `/stores/{id}`                          | Elimina un negozio senza vendite                               | 204, 404, 409              |
| GET    | `/sales?from=&to=&storeId=&page=&size=` | Vendite paginate, dalla più recente                            | 200                        |
| POST   | `/sales`                                | Registra una vendita (`unitPrice` facoltativo: listino)        | 201, 400, 404, 409         |
| GET    | `/kpi/summary`                          | Fatturato, margine, margine %, pezzi, valore medio riga        | 200                        |
| GET    | `/kpi/monthly`                          | Andamento mensile con obiettivo                                | 200                        |
| GET    | `/kpi/stores`                           | Classifica negozi: fatturato, margine, obiettivo %, resa al m² | 200                        |
| GET    | `/kpi/districts`                        | Vendite per distretto                                          | 200                        |
| GET    | `/kpi/categories`                       | Vendite per categoria                                          | 200                        |
| GET    | `/kpi/top-products?limit=`              | Prodotti per fatturato (`limit` da 1 a 50, predefinito 10)     | 200                        |
| GET    | `/kpi/channel?channel=`                 | Negozio e online: visitatori, conversione, scontrino, UPT      | 200, 400                   |
| GET    | `/kpi/funnel`                           | Funnel online, abbandono del carrello, pagamenti non riusciti  | 200                        |
| GET    | `/kpi/hourly?channel=`                  | Scontrini, ingressi e conversione per ora del giorno           | 200, 400                   |
| GET    | `/kpi/daily-snapshot?date=`             | Sintesi di un giorno in PNG 1280×720 (ieri o fino a 30 giorni fa) | 200, 400                |
| GET    | `/kpi/evening-block?date=`              | Blocco serale in PNG 1280×720: previsioni, magazzino e resi, assortimento e saldi | 200, 400 |
| GET    | `/kpi/evening-block/text?date=`         | Gli stessi numeri in un testo fisso, senza modelli linguistici  | 200, 400 |
| GET    | `/kpi/forecast?from=&to=&measure=&store=` | Previsto (modello o riferimento), consuntivo e scostamento; predefinito: 14 giorni indietro e 28 avanti | 200, 400 |
| GET    | `/kpi/anomalies?from=&to=&measure=&threshold=` | Giorni con scostamento oltre la soglia (predefinita 35%) | 200, 400 |
| POST   | `/forecast/runs`                        | Calcola subito le previsioni (ADMIN, chiave n8n)               | 200, 409                   |
| POST   | `/forecast/reconstructions?origin=`     | Ricostruisce a posteriori i 7 giorni dopo una data passata     | 200, 400, 409              |
| POST   | `/imports` (multipart, campo `files`)   | Importa uno o più file dei negozi: un report per file          | 200, 400                   |
| POST   | `/imports/inbox`                        | Importa i file della cartella `da-importare`                   | 200                        |
| POST   | `/imports/sample-files?from=&to=`       | Simulatore dei negozi: scrive i file dei giorni indicati       | 200, 400, 409              |
| GET    | `/imports?limit=`                       | Registro degli import, dal più recente                         | 200                        |
| GET    | `/imports/{id}`                         | Dettaglio di un import con le righe scartate                   | 200, 404                   |
| POST   | `/assistant/ask`                        | Domanda all'assistente (solo MANAGER), `mode` = `KPI` (predefinita) o `ESTESO`; `503` senza `OPENAI_API_KEY` | 200, 400, 403, 503  |
| GET    | `/raw/tables`                           | Tabelle consultabili dello schema dell'applicazione e di `thelook` (MANAGER, ADMIN) | 200, 403 |
| GET    | `/raw/tables/{schema}/{table}?limit=100` | Prime righe (1-100) con tipo e valori vuoti per colonna; dati personali mascherati per chi non è ADMIN | 200, 400, 403 |
| GET    | `/assistant/daily-summary?date=`        | Commento di un giorno tra ieri e 30 giorni fa (MANAGER, chiave n8n) | 200, 400            |

### Formato degli errori

Gli errori seguono la RFC 9457 (`application/problem+json`). Gli errori di validazione includono la mappa
`errors` campo → messaggio; le violazioni di regole riferite a un campo includono `field`.

```json
{
  "type": "about:blank",
  "title": "Dati non validi",
  "status": 400,
  "detail": "Uno o più campi non superano la validazione",
  "instance": "/api/v1/stores",
  "errors": {
    "code": "Il codice è obbligatorio",
    "province": "La provincia è una sigla di 2 lettere"
  }
}
```

---

## Front-end

### Thymeleaf (lato server)

Pagine generate dal backend sulla porta 8081: dashboard con KPI, grafico mensile e classifiche; gestione
negozi; elenco e registrazione delle vendite. Usano i controller di `web/` e gli stessi service delle API.
Hanno lo stesso aspetto dell'app React: il CSS di Tabler arriva come dipendenza Maven (webjar, servito da
`/webjars/`), le pagine usano le classi native (barra, schede, tabelle, moduli con `th:errorclass="is-invalid"`)
e `static/css/app.css` contiene solo poche regole del progetto. Le icone sono SVG di Tabler Icons in
`templates/fragments/icone.html`.

### React (lato client)

Applicazione Vite + React nella cartella `frontend/`. L'interfaccia usa il CSS di [Tabler](https://tabler.io)
(licenza MIT): barra e schede KPI con le classi native, le altre pagine tramite un foglio di stile "ponte"
(`src/App.css`) che veste le classi del progetto con le variabili di Tabler. Pagine principali:

- **Dashboard**: quattro KPI, fatturato mensile contro obiettivo (Recharts), classifica dei negozi, filtro per periodo;
- **Negozi**: CRUD con filtro per distretto. Gli errori 400 e 409 restituiti dal server sono mostrati sotto il campo corrispondente.

In sviluppo il proxy di Vite (`frontend/vite.config.js`) inoltra le chiamate `/api` a `http://localhost:8081`,
quindi il backend non richiede configurazione CORS.

```powershell
cd frontend
npm run dev        # sviluppo, http://localhost:5173/app/
npm run lint       # analisi statica (Oxlint)
npm run build      # build ottimizzata in frontend/dist
```

---

## Sito su GitHub Pages e demo locale

Il sito del progetto è una pagina statica: una vetrina con descrizione e schermate e, sotto `docs/`, le pagine di documentazione in HTML. Si trova nella cartella `site/` e lo pubblica il flusso `.github/workflows/site-pages.yml` a ogni push su `main` che modifica `site/`, oppure a mano dalla scheda _Actions_. Indirizzo: <https://Auticad.github.io/retail-analytics-omnichannel/>

GitHub Pages pubblica solo file statici e non può eseguire Spring Boot né MySQL: per questo il sito mostra schermate e non l'applicazione in funzione, che si avvia in locale (sezione [Avvio](#avvio)).

### Demo statica del front-end (solo in locale)

Il front-end React ha anche una **modalità demo**: invece di chiamare le API legge un'istantanea delle loro risposte, salvata in file JSON. Non è pubblicata, ma permette di provare l'interfaccia senza backend.

|                         | Applicazione completa           | Demo statica                                                       |
| ----------------------- | ------------------------------- | ------------------------------------------------------------------ |
| Dati                    | Letti da MySQL a ogni richiesta | Istantanea in `frontend/public/demo/*.json`                        |
| Periodo della dashboard | Date libere                     | Tre periodi predefiniti: ultimi 12 mesi, anno 2025, 2026 (gen–ott) |
| Negozi                  | CRUD completo                   | Elenco e filtro per distretto; le modifiche mostrano un avviso     |
| Indirizzo               | `http://localhost:5173/app/`    | `http://localhost:4173/retail-analytics/` (anteprima locale)       |

### Come funziona

- `vite build --mode demo` attiva la modalità demo (`import.meta.env.MODE === 'demo'`) e imposta il percorso
  base `/retail-analytics/` (o il valore della variabile `DEMO_BASE`);
- in modalità demo `frontend/src/api/client.js` legge `demo/<chiamata>.json` invece di chiamare `/api/v1`,
  e rifiuta le operazioni di scrittura con un messaggio.

### Rigenerare l'istantanea

1. Con il backend avviato, genera l'istantanea dei dati:

   ```powershell
   cd frontend
   npm run demo:snapshot
   ```

   Lo script interroga `http://localhost:8081/api/v1` e scrive i file in `frontend/public/demo/`
   (indirizzo diverso: variabile `API_URL`).

2. Prova la demo in locale, a backend spento:

   ```powershell
   npm run build:demo
   npm run preview:demo      # http://localhost:4173/retail-analytics/
   ```

L'istantanea è un insieme di file tracciati da Git e va rigenerata solo se cambiano i dati di esempio o la
forma delle API.
---

## Power BI

Il progetto offre due canali verso Power BI.

|            | Viste sul database                                                            | API REST                                     |
| ---------- | ----------------------------------------------------------------------------- | -------------------------------------------- |
| Sorgente   | `v_dim_date`, `v_dim_store`, `v_dim_product`, `v_fact_sales`, `v_fact_target` | `/api/v1/kpi/*`                              |
| Connettore | MySQL database (utente di sola lettura `retail_bi`)                           | Web, risposta JSON                           |
| Calcoli    | Misure DAX nel modello                                                        | Già eseguiti dall'applicazione               |
| Uso tipico | Analisi libera per data, negozio, prodotto                                    | Numeri ufficiali, database non raggiungibile |

Dalla migrazione `V14` ci sono anche `v_fact_forecast`, `v_fact_stock`, `v_fact_return`, `v_fact_assortment` e
`v_fact_season_balance`, per le pagine su previsioni, giacenze, resi, assortimento e saldi (colonne nel
[dizionario del modello a stella](dizionario-dati-stella.md)).

Nella cartella `powerbi/`:

- `sorgenti.pq`: query Power Query (M) per entrambi i canali;
- `misure.dax`: misure del modello (Fatturato, Margine, Margine %, Pezzi, Valore medio riga, Obiettivo,
  Obiettivo al periodo, Raggiungimento %, Fatturato YTD, Fatturato al m², e altre).

Prerequisito: `v_dim_date` contrassegnata come tabella data sulla colonna `date_value`.

![tabler-omni](../powerbi/tabler-omni.png)

![dati-grezzi](../powerbi/dati-grezzi.png)

![Modello a stella](../powerbi/modello_stella.png)

![Report Sintesi](../powerbi/report-sintesi.png)

![Report Negozi](../powerbi/report-negozi.png)

![Report Prodotti](../powerbi/report-prodotti.png)

![Dashboard-Thymeleaf](../powerbi/Dashboard-Thymeleaf.png)

![Dashboard-Sprin Boot](../powerbi/Dashboard-Sprin%20Boot.png)

![Swagger UI](../powerbi/Swagger%20UI.png)
---

## File dei negozi

Ogni sera ogni punto vendita invia tre tipi di file, in UTF-8, con il punto e virgola come separatore e la
virgola nei decimali (il formato che Excel in italiano apre senza conversioni). Tipo, negozio e giorno stanno
nel nome del file, per esempio `vendite_MI01_20261124.csv`.

| File                            | Chi lo invia          | Colonne                                                                          |
| ------------------------------- | --------------------- | -------------------------------------------------------------------------------- |
| `vendite_NEGOZIO_AAAAMMGG.csv`  | Negozi fisici e WEB01 | `scontrino;riga;data_ora;ean;quantita;prezzo;sconto;pagamento;cassa`             |
| `ingressi_NEGOZIO_AAAAMMGG.csv` | Negozi fisici         | `ora;ingressi`                                                                   |
| `funnel_WEB01_AAAAMMGG.csv`     | Negozio online        | `sessioni;prodotti_visti;aggiunte_carrello;checkout;pagamenti;ordini`            |

```
scontrino;riga;data_ora;ean;quantita;prezzo;sconto;pagamento;cassa
00001;1;2026-11-24 10:05:13;2100000098002;1;105,05;0,00;CONTANTI;C02
00001;2;2026-11-24 10:05:13;2100000083473;2;5,00;1,00;CONTANTI;C02
```

`prezzo` è il prezzo unitario di listino, `sconto` lo sconto totale della riga in euro: l'importo è
`prezzo × quantita − sconto`. Il costo non è nel file: si ricava dall'anagrafica degli articoli tramite l'EAN.

**Regole dell'import.**

- **Anti-duplicato.** La chiave di una riga di vendita è negozio + scontrino + riga: un file importato di
  nuovo, o un file corretto che contiene righe già caricate, non le scrive una seconda volta. Lo stesso nome
  con lo stesso contenuto viene riconosciuto dall'impronta SHA-256 e non viene nemmeno letto.
- **Scarti per riga.** Una riga sbagliata (EAN sconosciuto, quantità non valida, data diversa da quella del
  file...) viene scartata con il motivo; le altre righe, anche dello stesso scontrino, vengono caricate. Il file
  corretto e reinviato aggiunge solo le righe mancanti.
- **File rifiutati per intero** se il nome, l'intestazione, la codifica o il negozio non sono validi.
- **Ingressi e funnel** sostituiscono il valore del giorno se diverso, e lo contano come aggiornato.
- **Registro.** Ogni file elaborato è una riga di `import_batch` con esito (`COMPLETED`, `PARTIAL`,
  `REJECTED`), contatori e durata; gli scarti sono in `import_rejection`.

**Cartella.** I file si possono caricare via API oppure lasciare in `dati/csv/da-importare`, accanto alla
cartella del progetto: `POST /api/v1/imports/inbox` li elabora e li sposta in `importati` o, se rifiutati per
intero, in `scartati`. La cartella è fuori dal repository e si cambia con `IMPORT_DIR`.

**Simulatore dei negozi.** `POST /api/v1/imports/sample-files` scrive in `da-importare` i file dei giorni
richiesti (al massimo 31), con lo stesso modello, seme e scala dello storico generato: i giorni nuovi
proseguono la serie, un giorno già presente produce file identici allo storico e, importato, dà zero righe nuove.

```powershell
$k = "<CHIAVE_N8N>"
Invoke-RestMethod -Method Post "http://localhost:8081/api/v1/imports/sample-files?from=2026-11-24" -Headers @{ 'X-API-Key' = $k }
Invoke-RestMethod -Method Post "http://localhost:8081/api/v1/imports/inbox" -Headers @{ 'X-API-Key' = $k } |
    Format-Table fileName, status, rowsRead, rowsLoaded, rowsDuplicate, rowsRejected
# un singolo file, con curl.exe incluso in Windows
curl.exe -H "X-API-Key: $k" -F "files=@vendite_MI01_20261124.csv" http://localhost:8081/api/v1/imports
```

---

## Ciclo serale

Ogni sera il report del giorno prima arriva al manager senza interventi manuali.

```
18:59  PC acceso: Docker Desktop (mysql_9, n8n), applicazione avviata all'accesso, gateway Power BI (servizio)
19:00  n8n ─► /actuator/health ─► /imports/sample-files (simulatore dei negozi, giorno precedente)
            ─► /imports/inbox ─► /imports (registro: 26 file attesi)
            ├─ problemi (file rifiutati, errori, file mancanti) ─► Telegram; Power BI NON aggiornato
            └─ tutto a posto ─► API Power BI: refresh del modello ─► controllo ogni minuto
                                ─► Telegram con fatturato del giorno e durata dell'aggiornamento
                                ─► workflow "report e commento" (senza attesa) ─► /assistant/daily-summary
                                ─► /kpi/daily-snapshot ─► Telegram: foto della sintesi con il commento in didascalia
                                   (senza immagine parte il solo testo)
                                ─► /kpi/evening-block/text e /kpi/evening-block ─► Telegram: seconda foto con il testo
                                   del blocco (se manca, un avviso; la sintesi parte comunque)
                                ─► email con commento, due immagini, link al report e alle tre pagine (Gmail SMTP)
```

| Pezzo                         | Dove                                   | Note                                                                      |
| ----------------------------- | -------------------------------------- | ------------------------------------------------------------------------- |
| Avvio dell'applicazione       | `scripts/windows/avvia-app.ps1`        | Attende che MySQL risponda, ritenta se Java si chiude (prova: `prova-avvio.ps1`), copia il JAR fuori da `target`, log in `..\esecuzione\logs` |
| Operazione pianificata        | `scripts/windows/registra-avvio.ps1`   | Una volta, da amministratore: avvio all'accesso a Windows                 |
| Arresto prima di sviluppare   | `scripts/windows/ferma-app.ps1`        | Chiude solo il processo Java sulla porta 8081                             |
| Workflow n8n                  | `n8n/ciclo-serale.json`                | Da importare in n8n, esportato inattivo; credenziali, flusso degli errori, sotto-workflow, ID Power BI e chat Telegram si impostano dopo l'import |
| Workflow del commento         | `n8n/report-e-commento.json`           | Avviato dal ciclo serale: foto della sintesi, commento ed email; senza `OPENAI_API_KEY` il commento è a testo fisso. Indirizzi, chat e URL del report sono segnaposto |
| Credenziali n8n               | nell'archivio credenziali di n8n       | Chiave tecnica `n8n` (Header Auth), Basic Auth Power BI (service principal), bot Telegram, SMTP Gmail (password per le app) |

**Perché l'email la invia n8n e non Power BI.** La sottoscrizione email di Power BI funziona, ma qui non può
consegnare: l'account del tenant ha solo la licenza Power BI Pro, senza casella di posta, e da un'area di lavoro
non Premium la sottoscrizione non raggiunge caselle esterne all'organizzazione. L'email di n8n arriva prima
(intorno alle 19:05), con gli stessi numeri e in più il commento e il link al report. L'invio usa Gmail con una
password per le app: con Outlook.com l'invio tramite Microsoft Graph veniva respinto dal postmaster (`5.7.501`).

**Perché niente aggiornamento pianificato di riserva.** Con un file rovinato o mancante n8n non aggiorna il modello
e il report resta quello del giorno prima, completo. Un aggiornamento pianificato alle 19:30 lo aggiornerebbe
comunque, con i dati di un negozio in meno; se invece n8n non parte, non c'è nemmeno un import da pubblicare.
In licenza Pro aggiornamenti pianificati e richieste via API condividono il limite di 8 al giorno.

**Sviluppo e ciclo.** L'applicazione avviata all'accesso occupa la porta 8081: prima di `spring-boot:run`
esegui `ferma-app.ps1`, dopo `avvia-app.ps1`. `verify` invece non la disturba, perché l'applicazione gira da
una copia del JAR fuori da `target`; per usare la versione appena costruita basta `ferma-app.ps1` seguito da
`avvia-app.ps1`. Alle 19:00 deve essere avviata, altrimenti n8n invia l'avviso "applicazione non raggiungibile".

---

## Configurazione

I parametri di connessione hanno un valore predefinito per lo sviluppo locale e si sovrascrivono con
variabili d'ambiente.

| Variabile             | Predefinito                                    | Significato                                                |
| --------------------- | ---------------------------------------------- | ---------------------------------------------------------- |
| `DB_HOST`             | `localhost`                                    | Host di MySQL                                              |
| `DB_PORT`             | `3310`                                         | Porta pubblicata dal container (`3311` con Docker Compose) |
| `DB_NAME`             | `retail_analytics`                             | Database                                                   |
| `DB_USER`             | `retail`                                       | Utente applicativo                                         |
| `DB_PASSWORD`         | valore di sviluppo in `application.properties` | Password dell'utente applicativo; la usa anche `compose.yaml` |
| `PAYMENT_SECRET`      | valore di sviluppo in `application.properties` | Segreto HMAC condiviso con il simulatore di pagamento (fase 4) |
| `POS_SECRET`          | valore di sviluppo in `application.properties` | Segreto HMAC condiviso con il terminale POS (fase 12); diverso da `PAYMENT_SECRET` |
| `POS_TERMINAL_URL`    | `http://localhost:8091`                        | Indirizzo del terminale POS (`http://pos-terminal:8091` nel container dell'app) |
| `MYSQL_ROOT_PASSWORD` | valore di sviluppo in `compose.yaml`           | Password di root, solo per lo stack Docker Compose         |
| `RETAIL_SECURITY_USERS_ADMIN`, `..._MANAGER`, `..._CASSA` | `config/local-secrets.properties` | Password degli utenti (fase 7)                 |
| `RETAIL_SECURITY_APIKEYS_POWERBI`, `..._N8N`, `..._DEMO`  | `config/local-secrets.properties` | Chiavi tecniche dei sistemi (fase 7)           |
| `IMPORT_DIR`          | `../dati/csv`, relativo alla cartella di avvio | Cartella dei file dei negozi (fase 8)                      |
| `TF_SERVING_URL`      | `http://localhost:8501`                        | Indirizzo di TensorFlow Serving (fase 13; `http://tf-serving:8501` nel container dell'app) |
| `TF_SERVING_TAG`      | `2.21.0`                                       | Versione dell'immagine `tensorflow/serving` in `compose.yaml` |
| `OPENAI_API_KEY`      | nessuno: assistente non attivo                 | Chiave OpenAI dell'assistente KPI (fase 11); solo variabile d'ambiente, mai in un file |
| `RETAIL_AI_PROVIDER`  | `openai`                                       | Fornitore del modello dell'assistente (fase 15): `openai` o `anthropic` |
| `RETAIL_ANTHROPIC_API_KEY` | nessuno: con `anthropic` l'assistente non è attivo | Chiave Anthropic; solo variabile d'ambiente, mai in un file. Non usare `ANTHROPIC_API_KEY` |

Giacenze e resi (fase 11-bis) si regolano in `application.properties`: `retail.assortimento.enabled` (calcolo
attivo, predefinito `true`), `retail.assortimento.settimane` (rilevazioni conservate, 13) e `retail.assortimento.cron`
(aggiornamento mattutino, `0 30 5 * * *`; `-` lo disattiva).

**Canale online di riferimento TheLook (fase 11-ter).** Lo schema `thelook`, nello stesso MySQL, contiene 12 mesi del
dataset pubblico *TheLook eCommerce* del team Looker di Google: un negozio online di moda **fittizio**, con dati
interamente sintetici. Lo carica una volta `scripts/thelook/prepara_thelook.py` (solo libreria standard di Python) con
`scripts/thelook/thelook.sql` eseguito come root: date spostate di 156 settimane esatte (dal 01/12/2025 al
30/11/2026), importi presi come euro senza conversione, orari in UTC, colonne usate dal progetto con i nomi del
progetto e le altre con quelli originali. L'applicazione lo legge in sola lettura (`GRANT SELECT`) e solo da due
posti: la pagina Dati grezzi e gli strumenti `funnelOnline` e `clientiOnline` della modalità Esteso. KPI, Power BI e
commento serale non lo vedono. Il nome dello schema è `retail.thelook.schema` (predefinito `thelook`).

Esempio in PowerShell, valido per la sessione corrente del terminale:

```powershell
$env:DB_PASSWORD = "<PASSWORD_APP>"
.\mvnw.cmd spring-boot:run
```

Altre impostazioni in `src/main/resources/application.properties`: porta `8081`, `ddl-auto=validate`
(lo schema lo governa Flyway), `open-in-view=false`, Actuator limitato a `health` e `info`, OpenAPI limitato
a `/api/**`.

> **Sicurezza.** I valori predefiniti presenti nel repository sono credenziali di sviluppo, valide solo per un
> database locale con dati di esempio. In qualsiasi altro ambiente le password si passano con variabili
> d'ambiente e non si salvano nei file. Il file `.env` e `config/local-secrets.properties` sono esclusi da Git.
> Con `PAYMENT_SECRET`, `POS_SECRET` o `DB_PASSWORD` ai valori predefiniti, l'applicazione parte solo con i profili `dev` e `test`.

### Dati del cliente del negozio online

Il checkout online è pubblico, quindi i dati del cliente sono controllati sul server (`CustomerRequest`,
espressioni in `InputRules`). La pagina React applica le stesse regole quando il cliente esce dal campo
(`frontend/src/api/validazioneCliente.ts`), solo per mostrare l'errore subito.

| Campo           | Regola                                                                          |
| --------------- | ------------------------------------------------------------------------------- |
| Nome, cognome   | Lettere anche accentate, spazio, apostrofo, trattino, punto; massimo 60         |
| Email           | Formato email con dominio completo (`nome@esempio.it`, non `nome@localhost`)    |
| Indirizzo       | Da 5 a 120 caratteri, con una lettera e un numero civico oppure `snc`           |
| CAP             | Esattamente 5 cifre                                                             |
| Città           | Come il nome, da 2 a 60 caratteri (`Reggio nell'Emilia`, `Bolzano/Bozen`)       |
| Provincia       | Sigla presente in `src/main/resources/geo/province-it.csv` (110 sigle)          |

L'elenco delle province segue l'Appendice XI del regolamento del Codice della strada, aggiornata dal
D.P.R. 183/2026 per il riordino della Sardegna (nuove sigle `OG`, `OT`, `VS`; `SU` = Sulcis Iglesiente).
Server e pagina leggono lo stesso file: per aggiornarlo basta modificare il CSV.

## Sicurezza

Riepilogo di come il progetto conserva le credenziali e protegge l'accesso (revisione del 30/11).

| Credenziale                                   | Dove si trova                                     | Forma                                                     |
| --------------------------------------------- | ------------------------------------------------- | --------------------------------------------------------- |
| Password di `admin`, `manager`, `cassa`       | `config/local-secrets.properties` (escluso da Git) | Hash bcrypt `{bcrypt}$2a$10$...`, generato con `HashPassword` |
| Chiavi tecniche `powerbi`, `n8n`, `demo`      | Stesso file; copie nelle credenziali di Power BI e n8n | 64 caratteri casuali; in memoria solo l'impronta SHA-256 |
| `OPENAI_API_KEY`, `RETAIL_ANTHROPIC_API_KEY`, `PAYMENT_SECRET`, `POS_SECRET`, `DB_PASSWORD` | Variabili d'ambiente del PC                   | In chiaro; con i valori predefiniti l'app parte solo in `dev` e `test` |
| Bot Telegram, SMTP Gmail, service principal Power BI | Archivio credenziali di n8n                | Cifrate da n8n (AES-256) con la chiave della sua installazione |

| Protezione                     | Come funziona                                                                                       |
| ------------------------------ | --------------------------------------------------------------------------------------------------- |
| Login delle persone            | Modulo `/login`, sessione, password verificate con bcrypt (costo 10, sale casuale per ogni hash)    |
| CSRF                           | Cookie `XSRF-TOKEN` e intestazione `X-XSRF-TOKEN` (modalità SPA di Spring Security)                 |
| Ruoli                          | Permessi minimi: la cassa vede solo le vendite, Power BI e la demo solo la lettura, l'admin non usa l'assistente a pagamento |
| Chiavi tecniche                | Intestazione `X-API-Key`; confronto a tempo costante sulle impronte SHA-256; chiavi sotto i 32 caratteri o segnaposto rifiutati all'avvio |
| Pagamenti                      | Link e notifica firmati con HMAC-SHA256, confronto a tempo costante, notifica idempotente con blocco del carrello |
| Segreti predefiniti            | `DefaultSecretsCheck`: avviso nel log con i profili `dev` e `test`, avvio bloccato con qualunque altro profilo |
| Repository                     | Segreti esclusi da `.gitignore`; workflow n8n esportati con segnaposto                              |
| Rete                           | n8n, MySQL di Docker Compose e simulatore di pagamento pubblicati solo su `127.0.0.1`               |

**Perché SHA-256 per le chiavi e bcrypt per le password.** Una chiave tecnica è casuale e lunga 64 caratteri:
nessuno la indovina per tentativi, quindi basta un'impronta veloce che permetta il confronto a tempo costante.
Una password scelta da una persona è molto più prevedibile: bcrypt è lento di proposito, e ogni tentativo
costa a chi attacca migliaia di volte di più.

Il dettaglio di ruoli, protezioni e limiti è in [docs/sicurezza.md](sicurezza.md).

**Cosa non copre.** Il traffico è HTTP senza TLS, adatto solo a `localhost`; non c'è un limite ai tentativi di
login; gli utenti sono in memoria e il cambio password richiede un riavvio. Vedi
[Limiti noti e sviluppi futuri](#limiti-noti-e-sviluppi-futuri).

---

## Previsioni con TensorFlow

Fase 13. L'addestramento è fuori dall'applicazione, in Python (`ml/previsioni/`), e legge i dati dal
database attraverso le viste `v_fact_sales`, `v_fact_traffic`, `v_dim_date` e `v_dim_store`. I modelli
si esportano come SavedModel in `ml/modelli/` (cartella non versionata); TensorFlow Serving li pubblica sulla
porta 8501 e l'applicazione Spring li interroga (vedi [In esercizio](#in-esercizio)).

| Cosa                | Dettaglio                                                                                                               |
| ------------------- | ----------------------------------------------------------------------------------------------------------------------- |
| Misure              | vendite giornaliere (euro) e ingressi giornalieri, per negozio fisico                                                    |
| Orizzonti           | 7, 16 e 28 giorni: un modello per ciascuno (12 modelli con le due varianti)                                              |
| Varianti            | senza meteo; con il meteo del giorno previsto (tabella `weather_daily`, migrazione V11)                                  |
| Riferimento         | stesso giorno dell'anno prima per la crescita recente (stagionalità ingenua); senza l'anno prima, o se allora il negozio era a zero, la settimana precedente più recente con vendite; zero a Natale, Capodanno e Pasqua se il negozio era a zero alla stessa festa dell'anno prima |
| Prova               | le ultime 8 settimane restano fuori dall'addestramento; si confrontano MAPE e WAPE del modello e del riferimento       |
| Criterio di scelta  | si usa il modello solo se batte il riferimento sia sul MAPE sia sul WAPE delle 8 settimane, altrimenti il riferimento   |

```bash
cd ml/previsioni
python3 -m venv ~/venv-previsioni && source ~/venv-previsioni/bin/activate   # nella home di WSL2, non su /mnt/c: molto più veloce
pip install -r requirements.txt
export DB_PASSWORD='...'                 # password dell'utente del database; DB_HOST e DB_PORT se non è 127.0.0.1:3310
python -m previsioni meteo scarica       # clima di riferimento da Open-Meteo (7 richieste, cache in ml/previsioni/dati/)
python -m previsioni meteo genera        # meteo storico sintetico, tarato su quel clima e legato agli ingressi
python -m previsioni meteo carica        # lo scrive in weather_daily (source = SINTETICO)
python -m previsioni addestra            # addestra, confronta ed esporta; risultati in ml/modelli/risultati.csv
python -m previsioni verifica            # ricarica i modelli esportati e ricalcola il MAPE: deve coincidere
python -m previsioni verifica-serving    # confronta TensorFlow Serving e la tabella forecast con Python
python -m pytest                         # test della pipeline
```

**Meteo: cosa è reale e cosa no.** Le vendite, gli ingressi e i report di Power BI storici non cambiano. Per il periodo
storico `weather_daily` contiene un meteo **sintetico** (colonna `source = 'SINTETICO'`): generato dal progetto, con medie
mensili di temperatura e pioggia uguali a quelle reali della provincia (archivio Open-Meteo, 2015-2024) e con la pioggia
resa più probabile nei giorni in cui gli ingressi sono sotto l'atteso. Non è il tempo che ha fatto davvero in quei giorni, e il
legame con gli ingressi è costruito: un modello che usa il meteo e migliora lo trova per costruzione, non per scoperta.
Ogni analisi che usa il meteo dichiara la fonte.

**Attribuzione.** Clima di riferimento: [Weather data by Open-Meteo.com](https://open-meteo.com/), licenza
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/); i dati modificati (aggregati in medie mensili e usati per
generare serie nuove) non sono quelli originali. Open-Meteo si basa, fra l'altro, sulla reanalisi ERA5 di ECMWF
(Copernicus Climate Change Service). Uso non commerciale senza chiave. Il **meteo previsto** dei giorni futuri arriva
dall'API di previsione di [Open-Meteo.com](https://open-meteo.com/) (fino a 16 giorni), con la stessa licenza; la pagina
delle previsioni riporta l'attribuzione.

### In esercizio

```powershell
docker compose up -d tf-serving      # una volta; dopo un riaddestramento: docker compose restart tf-serving
```

| Cosa | Come |
| --- | --- |
| Quando si calcola | da solo, in un thread a parte, dopo `/imports/inbox` (ciclo serale): l'import e i report non aspettano |
| Da quale giorno | dall'ultimo giorno completo (tutti i negozi con vendite e ingressi); i 28 giorni successivi |
| Modello o riferimento | il modello solo dove il contratto dice `modello`, mai nei giorni di chiusura o con uno zero fra i giorni di confronto |
| Senza Open-Meteo | previsioni con le varianti senza meteo, segnalate in `weatherNote` |
| Senza TensorFlow Serving | previsto dal riferimento stagionale, `serving = NON_DISPONIBILE` |
| Disattivare | `retail.forecast.dopo-import=false` (calcolo automatico), `retail.forecast.meteo-attivo=false` (richieste a Open-Meteo) |

Le previsioni dei giorni già trascorsi non si riscrivono: ricevono consuntivo e scostamento. Le ricostruzioni a
posteriori sono marcate `RICOSTRUITA` e usano il meteo in archivio, quindi risultano più favorevoli di una previsione vera.

---

## Documentazione di approfondimento

Le pagine della cartella [`docs/`](./) spiegano un'area alla volta, tutte con la stessa struttura in
quattro parti: panoramica, decisioni e motivi, come si verifica, limiti dichiarati.

| Pagina | Di che cosa parla |
| --- | --- |
| [Architettura e dati](architettura-e-dati.md) | Strati del codice, tabelle e viste, migrazioni, generatore dei dati di esempio |
| [KPI](kpi.md) | Formule degli indicatori, periodo predefinito, omnicanale e funnel |
| [Negozio online e pagamenti](negozio-online-e-pagamenti.md) | Dal carrello allo scontrino: contanti, carta simulata, terminale POS |
| [Sicurezza](sicurezza.md) | Accessi, ruoli, segreti, protezioni e limiti |
| [Previsioni](previsioni.md) | Modelli, riferimento stagionale, verifica sui dati |
| [Diagramma ER](diagramma-er.md) | Le tabelle e le relazioni del database, in sette diagrammi Mermaid |
| [Diagramma ER a colori](diagramma-er-progetto.html) | Lo stesso schema in una pagina HTML con figure a colori per dominio, le viste di Power BI e i punti deboli; si apre nel browser dopo il clone (GitHub ne mostra il sorgente) |
| [Assistente](assistente.md) | Domande in italiano, commento del giorno, controllo dei numeri e testo fisso |
| [Automazioni e report](automazioni-e-report.md) | Ciclo serale n8n, aggiornamento di Power BI, messaggi e immagine di sintesi |
| [Assortimento e saldi](assortimento-e-saldi.md) | Riordino, sconti, programma saldi, margine di stagione e outlet |
| [Esercizio DuckDB e Parquet](duckdb.md) | Esportare tabelle in Parquet, interrogarle con DuckDB e confrontarle con MySQL; ricreare `dati/` (non versionata) con `ricrea_dati.py` |
| [Laboratorio degli scenari estremi](laboratorio-scenari.md) | Provare previsioni e anomalie su otto situazioni anomale, in un database di prova separato |
| [Costi e upgrade](costi-e-upgrade.md) | Funzioni che richiedono una spesa o un piano superiore, o che si sono evitate per questo motivo, con fonte e data di verifica |
| [Messa in rete e configurazione](pubblicazione.md) | Profili, segreti, contenitori, cosa manca per esporre l'applicazione |

---

## Test

| Livello      | Classe                         | Cosa verifica                                                                                                                        | Requisiti      |
| ------------ | ------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------ | -------------- |
| Unitario     | `SaleServiceTest`              | Regole di registrazione vendita: prezzo di listino o scontato, data precedente all'apertura, negozio non attivo, negozio inesistente | Nessuno        |
| Unitario     | `CustomerRequestTest`          | Regole dei dati del cliente online con il validatore vero: valori accettati e rifiutati campo per campo                              | Nessuno        |
| Unitario     | `ItalianProvincesTest`         | Elenco chiuso delle province: 110 sigle, riordino della Sardegna, sigle inesistenti rifiutate                                       | Nessuno        |
| Unitario     | `SalesFileParserTest`, `StoreFileNameTest`, `CsvSupportTest` | Formato dei file dei negozi: nome, intestazione, numeri con la virgola, ogni motivo di scarto  | Nessuno        |
| Unitario     | `StoreFileWriterTest`          | Simulatore dei negozi: file rilette senza scarti, stessi totali del modello, giorno dello storico rigenerato identico                | Nessuno        |
| Integrazione | `ImportIT`                     | Import su MySQL reale: stesso file due volte, 3 righe errate, file rifiutati, tutti i negozi in meno di 30 secondi, permessi          | Docker avviato |
| Strato web   | `StoreApiControllerTest`       | Controller, validazione, JSON e ProblemDetail con il service simulato (`@WebMvcTest`)                                                | Nessuno        |
| Unitario     | `NumberGuardTest`, `DailySummaryServiceTest`, `KpiToolsTest`, `AssistantIstruzioniTest` | Assistente: controllo dei numeri, cache e testo fisso, strumenti in sola lettura, istruzioni delle due modalità; nessuna chiamata a OpenAI | Nessuno |
| Unitario     | `AssortimentoToolsTest`, `AssortimentoServiceTest` | Strumenti della modalità Esteso: filtri e date, elenco chiuso in sola lettura; copertura, tassi di reso, negozi e categorie sconosciuti | Nessuno |
| Integrazione | `DatiAssortimentoIT`           | Giacenze e resi su MySQL reale: rilevazioni del lunedì, resi fra lo 0,5 e il 3% e successivi alla vendita, secondo calcolo identico | Docker avviato |
| Unitario     | `DatiGrezziServiceTest`, `CanaleOnlineServiceTest`, `CanaleOnlineToolsTest` | Dati grezzi: elenco chiuso, limite, mascheramento per ruolo, qualità colonna; canale TheLook: tassi, fonte dichiarata, schema mancante, raggruppamenti chiusi | Nessuno |
| Integrazione | `DatiGrezziIT`                 | Dati grezzi su MySQL reale: tabelle senza Flyway, manager con colonne mascherate, ordine per chiave, 400 fuori elenco e oltre 100 righe, 403 alla cassa | Docker avviato |
| Unitario     | `SnapshotRendererTest`, `DailySnapshotServiceTest` | Immagine della sintesi: PNG 1280×720 anche senza vendite e senza schermo, obiettivo del mese, giorni ammessi | Nessuno |
| Strato web   | `KpiSnapshotControllerTest`    | Endpoint dell'immagine: tipo PNG, nome del file, niente cache, errori in problem+json                                               | Nessuno        |
| Unitario     | `DefaultSecretsCheckTest`, `HashPasswordTest` | Segreti predefiniti bloccati fuori da `dev` e `test`; hash bcrypt accettato dall'encoder dell'applicazione, password corte o diverse rifiutate | Nessuno |
| Strato web   | `AssistantApiControllerTest`   | Endpoint dell'assistente: JSON, validazione, modalità predefinita e sconosciuta, `503` senza modello                                 | Nessuno        |
| Unitario     | `FeatureBuilderTest`, `ForecastClientsTest`, `CompletenessTest` | Previsioni: ingressi dei modelli uguali a quelli di Python, giorni di festa, client di TensorFlow Serving e Open-Meteo, ultimo giorno completo | Nessuno |
| Integrazione | `ForecastIT`                   | Calcolo su MySQL reale con TensorFlow Serving e Open-Meteo finti: scelta del modello, servizi assenti, consuntivi, anomalie, permessi | Docker avviato |
| Integrazione | `RetailAnalyticsApplicationIT` | Applicazione completa su MySQL reale: migrazioni, KPI, CRUD negozi, vendite, dashboard, OpenAPI                                      | Docker avviato |

```powershell
.\mvnw.cmd test      # test unitari e di strato web
.\mvnw.cmd verify    # aggiunge i test di integrazione (Testcontainers, immagine mysql:9)
```

`verifica.bat` esegue `verify` e scrive l'esito in `verifica-log.txt` (escluso da Git).

---

## Struttura del repository

```
retail-analytics/
├── src/main/java/io/github/auticad/retail/
│   ├── api/            controller REST e gestione errori (ProblemDetail)
│   ├── web/            controller MVC e form Thymeleaf
│   ├── service/        regole di business e transazioni
│   ├── repository/     Spring Data JPA + query KPI con JdbcClient
│   ├── domain/         entità JPA
│   ├── dto/            record di ingresso e uscita con validazione
│   ├── imports/        import dei file serali dei negozi (formato, controlli, registro)
│   ├── forecast/       previsioni: ingressi dei modelli, TensorFlow Serving, Open-Meteo (fase 13)
│   ├── generator/      generatore dello storico e simulatore dei file dei negozi
│   ├── assistant/      assistente KPI con Spring AI: strumenti, commento del giorno, controllo dei numeri
│   ├── report/         immagine PNG della sintesi del giorno (Java2D)
│   ├── security/       accesso: ruoli, chiavi tecniche, controllo dei segreti predefiniti
│   ├── tools/          HashPassword: riga {bcrypt} per config/local-secrets.properties
│   └── config/         configurazione di sicurezza, OpenAPI e app React
├── src/main/resources/
│   ├── db/migration/   migrazioni Flyway V1–V13 (schema, dati, viste, indici, import dei file, giacenze e resi, terminale POS, meteo, previsioni)
│   ├── templates/      pagine Thymeleaf
│   ├── static/css/     foglio di stile
│   └── application.properties
├── src/test/java/      test unitari, di strato web e di integrazione
├── frontend/           front-end React (Vite)
│   ├── public/demo/    istantanea dei dati per la demo locale
│   └── scripts/        script che genera l'istantanea
├── .github/workflows/  pubblicazione del sito su GitHub Pages
├── site/               sito statico: vetrina e documentazione in HTML
├── powerbi/            query M e misure DAX
├── n8n/                workflow del ciclo serale e del commento da importare in n8n
├── scripts/thelook/    caricamento una tantum dello schema thelook (fase 11-ter)
├── ml/previsioni/      addestramento delle previsioni in Python/TensorFlow e test (fase 13)
├── ml/serving/         elenco dei modelli per TensorFlow Serving
├── scripts/windows/    avvio e arresto dell'applicazione, operazione pianificata
├── laboratorio/        scenari estremi per previsioni e anomalie, su un database di prova (fase 13, vedi docs/laboratorio-scenari.md)
├── esercizi/duckdb/    esercizio DuckDB e Parquet, separato dall'applicazione (dati/ non versionata: si ricrea con ricrea_dati.py)
├── docs/               pagine di approfondimento (architettura, ER anche in versione HTML a colori, KPI, negozio online, sicurezza, previsioni, assistente, automazioni, assortimento, DuckDB, laboratorio degli scenari, costi e upgrade, messa in rete)
├── db/init/            script di creazione database e utenti
├── Dockerfile          immagine multi-stage dell'applicazione
├── compose.yaml        MySQL dedicato e applicazione containerizzata
├── verifica.bat        build e test completi con log
├── LICENSE             licenza MIT
└── mvnw, mvnw.cmd      Maven wrapper
```

Non versionati: `target/`, `frontend/node_modules/`, `frontend/dist/`, `.vscode/`, impostazioni di Eclipse,
`.env`, `ml/previsioni/.venv/`, `ml/previsioni/dati/`, `ml/modelli/`.

---

## Scelte progettuali

- **DTO come record separati dalle entità.** Il contratto delle API non cambia se cambia il modello JPA, e le
  regole di validazione stanno nei record (`StoreRequest`, `SaleRequest`).
- **Schema governato da Flyway.** Hibernate si limita a verificare la corrispondenza (`ddl-auto=validate`);
  ogni modifica allo schema è una migrazione versionata.
- **JPA per il CRUD, SQL esplicito per i KPI.** Le aggregazioni di reporting sono scritte con `JdbcClient`:
  più leggibili e controllabili di query JPQL equivalenti.
- **Errori in ProblemDetail.** Un unico formato per validazione, risorse assenti e regole di business, che i
  client REST (front-end React, Power BI, Swagger UI) interpretano allo stesso modo.
- **Un'unica fonte per i calcoli.** Dashboard Thymeleaf, front-end React e canale REST di Power BI usano le
  stesse query di `KpiRepository`.
- **Dati di esempio deterministici.** Generati in SQL con una funzione hash, rendono riproducibili sia le demo
  sia i test di integrazione.

---

## Limiti noti e sviluppi futuri

| Limite                                                            | Sviluppo previsto                                                       |
| ----------------------------------------------------------------- | ----------------------------------------------------------------------- |
| Utenti e chiavi in un file di configurazione, non in database     | Utenti su database, cambio password, blocco dopo tentativi falliti      |
| HTTP senza TLS: pensata per girare su `localhost`                 | HTTPS con certificato (reverse proxy) prima di qualsiasi esposizione in rete |
| Chiave di cifratura di n8n nello stesso volume delle credenziali  | Chiave passata con `N8N_ENCRYPTION_KEY` da un archivio di segreti, copia separata |
| Front-end React senza test automatici                             | Vitest + Testing Library                                                |
| Demo con periodi predefiniti                                      | Più periodi nell'istantanea, o un backend ospitato per la demo completa |
| Pagina vendite solo in Thymeleaf                                  | Pagina vendite paginata anche in React                                  |
| CAP, città e provincia controllati uno per uno, non tra loro      | Verifica di coerenza su una banca dati dei CAP                          |
| Resi non gestiti nei file dei negozi (quantità solo positive)     | Righe di reso con il riferimento allo scontrino originale               |
| Giacenze e resi simulati dalle vendite, non movimentati da arrivi e trasferimenti | Movimenti di magazzino (arrivi, trasferimenti, inventari) da un gestionale o da file dedicati |
| Canale TheLook fittizio, in un altro schema, con importi in dollari presi come euro e conversioni molto alte (dataset sintetico) | Dati di un e-commerce reale, o il canale online di WEB01 arricchito con fonte di traffico e dati demografici |
| Import sincrono: la risposta arriva a file elaborati              | Coda di lavoro e stato consultabile, se i volumi crescono               |
| Ciclo serale legato a un PC acceso alle 19:00                     | Mini PC o server sempre acceso; credenziale Power BI con service principal |
| Il controllo dei numeri del commento verifica che una cifra esista nei dati, non a quale grandezza è attribuita | Output strutturato del modello con riferimenti ai campi e testo composto dal codice |
| Assistente senza memoria della conversazione                      | Memoria della chat con Spring AI (`ChatMemory`)                          |
| Modalità Esteso: le regole su ambito e numeri sono istruzioni al modello, non controlli del codice | Valutazione periodica con domande trabocchetto; controllo automatico dei numeri anche sulle risposte |

---

## Licenza

Distribuito con licenza MIT: il codice si può usare, modificare e ridistribuire, anche a fini commerciali,
mantenendo l'avviso di copyright. Il testo completo è nel file [`LICENSE`](../LICENSE).

L'interfaccia React e le pagine Thymeleaf usano [Tabler](https://github.com/tabler/tabler) (© codecalm, licenza MIT)
e le icone [Tabler Icons](https://github.com/tabler/tabler-icons) (licenza MIT).

---

## Autore e contatti

**Pietro Cammise**

- GitHub: [github.com/Auticad](https://github.com/Auticad)
- LinkedIn: [linkedin.com/in/pietrocammise](https://www.linkedin.com/in/pietrocammise)
- Portfolio: [https://auticad.github.io/CV-Portfolio-Web/](https://auticad.github.io/CV-Portfolio-Web/)
- Email: pietro_cam@hotmail.com

Progetto realizzato a scopo formativo e di portfolio. I dati sono interamente sintetici.
