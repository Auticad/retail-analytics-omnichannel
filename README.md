# Retail Analytics

![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1.2-6DB33F?logo=springboot&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-9-4479A1?logo=mysql&logoColor=white)
![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)
![Power BI](https://img.shields.io/badge/Power_BI-schema_a_stella-F2C811)
![Spring AI](https://img.shields.io/badge/Spring_AI-2.0-6DB33F?logo=spring&logoColor=white)
![License](https://img.shields.io/badge/licenza-MIT-blue)

Applicazione full-stack per l'analisi delle vendite di una rete di negozi sportivi con canale online: backend
Spring Boot con API REST, due interfacce web (Thymeleaf e React), un modello a stella per Power BI, un ciclo
serale automatico e un assistente per i KPI. **I dati sono interamente sintetici.**

**[Sito del progetto](https://Auticad.github.io/retail-analytics-omnichannel/)** ·
**[README esteso](docs/README-esteso.md)** (installazione, configurazione, API, sicurezza) ·
**[Documentazione](docs/)**

> **Summary (EN).** Full-stack retail sales analytics. A Spring Boot 4 / Java 21 backend exposes a documented
> REST API over MySQL (schema and data managed by Flyway). The same KPI queries feed a Thymeleaf UI, a React
> single-page app and Power BI, through read-only star-schema views and a Power BI report with DAX measures.
> A nightly n8n workflow imports store files and refreshes the Power BI model; a Spring AI assistant answers
> KPI questions through read-only tools and its figures are checked against the computed data. Synthetic data;
> the documentation is in Italian.

## Che cosa fa

- **KPI.** Fatturato, margine, pezzi, valore medio riga, andamento mensile con obiettivo, classifiche per
  negozio, distretto, categoria e prodotto; KPI omnicanale (ingressi × conversione × scontrino medio) e funnel online.
- **Power BI.** Viste `v_dim_*` e `v_fact_*` per uno schema a stella, utente MySQL di sola lettura, query M e
  misure DAX in [`powerbi/`](powerbi/).
- **Import serale.** I file dei negozi (vendite, ingressi, funnel online) si caricano da API o da cartella, con
  anti-duplicato, scarti motivati e registro degli import.
- **Ciclo automatico.** Ogni sera alle 19:00 n8n importa i file, aggiorna il modello Power BI e invia l'esito su
  Telegram; segue la sintesi del giorno con un commento (Telegram ed email).
- **Previsioni.** Vendite e ingressi dei successivi 28 giorni per negozio, con TensorFlow Serving o un riferimento
  stagionale, meteo previsto e segnalazione degli scostamenti anomali.
- **Assistente KPI.** Domande in italiano con tool calling in sola lettura su Spring AI; i numeri della risposta
  vengono solo dagli strumenti e il commento serale è controllato automaticamente. Serve una chiave API
  (`OPENAI_API_KEY`); senza, tutto il resto funziona.
- **Qualità.** Errori in formato ProblemDetail (RFC 9457), API documentata con OpenAPI, accesso con ruoli
  (`admin`, `manager`, `cassa`), test su tre livelli.

Dashboard Thymeleaf, front-end React e canale REST per Power BI leggono le stesse query; le misure DAX del modello
a stella riproducono le stesse definizioni (vedi [KPI](docs/kpi.md)).

## Schermate

![Report Power BI: sintesi](powerbi/report-sintesi.png)

![Report Power BI: negozi](powerbi/report-negozi.png)

![KPI omnicanale](powerbi/tabler-omni.png)

![Assistente KPI: una domanda in italiano e la risposta con i numeri calcolati dall'applicazione](docs/img/assistente-kpi.gif)

Report Power BI sul modello a stella (anno 2026) e pagina «Omnicanale» dell'applicazione. Dati sintetici.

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

    SVC -- "previsioni" --> TFS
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
| Servizi            | `service/`    | Regole di business, transazioni, eccezioni applicative                                                 |
| Accesso ai dati    | `repository/` | Spring Data JPA per il CRUD, SQL esplicito con `JdbcClient` per le query di reporting                  |
| Dominio e contratti | `domain/`, `dto/` | Entità JPA; record Java con le regole di validazione                                              |

**Stack:** Java 21, Spring Boot 4.1.2, MySQL 9 con Flyway, springdoc-openapi, Thymeleaf e React 19 con Vite 8,
Recharts e Tabler, JUnit 5, Testcontainers, Docker Compose, Power BI Desktop.

## Modello dati

```
                    v_dim_date
                        │ date_key
v_dim_store ────── v_fact_sales ────── v_dim_product
   store_key                              product_key
        └───────── v_fact_target ───── v_dim_date
```

![Modello a stella in Power BI](powerbi/modello_stella.png)

Le viste appiattiscono le tabelle normalizzate (per esempio `v_dim_store` include nome e responsabile del
distretto). Il database parte da un campione di Flyway (3 distretti, 12 negozi, 6 categorie, 24 prodotti, circa
35.000 righe di vendita). Con il profilo `dev`, quello predefinito, un generatore deterministico lo sostituisce con
un catalogo di circa 2.500 articoli e uno storico di circa 1,8 milioni di righe, che crescono con l'import serale.
Tabelle e relazioni: [diagrammi ER](docs/diagramma-er.md) e [architettura e dati](docs/architettura-e-dati.md); colonne delle viste: [dizionario dati](docs/dizionario-dati-stella.md).

## Avvio rapido

Servono Git e Docker Desktop. Con l'applicazione in container non servono né JDK né Node.

```powershell
git clone https://github.com/Auticad/retail-analytics-omnichannel.git
cd retail-analytics-omnichannel
Copy-Item .env.example .env      # poi compila i valori obbligatori (vedi sotto)
docker compose --profile app up -d --build
```

Nel file `.env` vanno impostati due valori per MySQL, i segreti dei simulatori di pagamento e del terminale POS, e le
password di `admin`, `manager` e `cassa` (almeno 16 caratteri, senza spazi e senza `$`). Senza password un utente
resta disattivato. Il primo avvio genera i dati di esempio e impiega più tempo dei successivi.

| Indirizzo                             | Contenuto                              |
| ------------------------------------- | -------------------------------------- |
| http://localhost:8081/                | Dashboard Thymeleaf (accesso richiesto) |
| http://localhost:8081/app/            | Front-end React                        |
| http://localhost:8081/swagger-ui.html | Documentazione interattiva delle API   |
| http://localhost:8081/actuator/health | Stato dell'applicazione                |

Altre strade (VS Code, avvio manuale, JAR unico), credenziali e chiavi: [README esteso](docs/README-esteso.md#avvio).

## Documentazione

Ogni pagina di [`docs/`](docs/) ha la stessa struttura: panoramica, decisioni e motivi, come si verifica, limiti.

| Pagina | Di che cosa parla |
| --- | --- |
| [README esteso](docs/README-esteso.md) | Installazione, configurazione, API REST, file dei negozi, ciclo serale, sicurezza, struttura del repository |
| [Architettura e dati](docs/architettura-e-dati.md) | Strati del codice, tabelle e viste, migrazioni, generatore dei dati |
| [KPI](docs/kpi.md) | Formule degli indicatori, periodo predefinito, omnicanale e funnel |
| [Diagramma ER](docs/diagramma-er.md) | Tabelle e relazioni in sei diagrammi Mermaid |
| [Dizionario dati](docs/dizionario-dati-stella.md) | Viste del modello a stella: colonne, significato, origine |
| [Sicurezza](docs/sicurezza.md) | Accessi, ruoli, segreti, protezioni e limiti |
| [Previsioni](docs/previsioni.md) | Modelli, riferimento stagionale, verifica sui dati |
| [Assistente](docs/assistente.md) | Domande in italiano, commento del giorno, controllo dei numeri |
| [Automazioni e report](docs/automazioni-e-report.md) | Ciclo serale n8n, aggiornamento di Power BI, messaggi |
| [Negozio online e pagamenti](docs/negozio-online-e-pagamenti.md) | Dal carrello allo scontrino: contanti, carta simulata, terminale POS |
| [Assortimento e saldi](docs/assortimento-e-saldi.md) | Riordino, sconti, programma saldi, margine di stagione |
| [DuckDB e Parquet](docs/duckdb.md) | Esportare tabelle in Parquet e interrogarle con DuckDB |
| [Laboratorio degli scenari](docs/laboratorio-scenari.md) | Previsioni e anomalie su otto situazioni estreme |
| [Percorso per sviluppatori junior](docs/percorso-junior/README.md) | Esercizi guidati e verificabili per costruire in piccolo le basi del progetto |
| [Costi e upgrade](docs/costi-e-upgrade.md) | Funzioni che richiedono una spesa, con fonte e data di verifica |
| [Messa in rete](docs/pubblicazione.md) | Profili, segreti, contenitori, cosa manca per esporre l'applicazione |

## Test

Test unitari, di strato web (`@WebMvcTest`) e di integrazione su MySQL reale con Testcontainers (immagine `mysql:9`).

```powershell
.\mvnw.cmd test      # test unitari e di strato web
.\mvnw.cmd verify    # aggiunge i test di integrazione (serve Docker avviato)
```

Elenco delle classi di test e di ciò che verificano: [README esteso](docs/README-esteso.md#test).

## Limiti noti

- Pensata per girare su `localhost`: HTTP senza TLS, da mettere dietro un reverse proxy prima di esporla in rete.
- Utenti e chiavi in un file di configurazione, non in database.
- Giacenze e resi sono simulati a partire dalle vendite; il canale online TheLook è un dataset sintetico.
- Il ciclo serale dipende da un PC acceso alle 19:00.
- L'assistente non ha memoria della conversazione.

Tabella completa con gli sviluppi previsti: [README esteso](docs/README-esteso.md#limiti-noti-e-sviluppi-futuri).

## Licenza

MIT: il testo è nel file [`LICENSE`](LICENSE). L'interfaccia usa [Tabler](https://github.com/tabler/tabler) e
[Tabler Icons](https://github.com/tabler/tabler-icons) (licenza MIT).

## Autore

**Pietro Cammise** · Data & BI Analyst · Java & AI Developer

- CV: [auticad.github.io/cv_cammise](https://auticad.github.io/cv_cammise)
- Portfolio: [auticad.github.io/CV-Portfolio-Web](https://auticad.github.io/CV-Portfolio-Web/)
- GitHub: [github.com/Auticad](https://github.com/Auticad)
- LinkedIn: [linkedin.com/in/pietrocammise](https://www.linkedin.com/in/pietrocammise)
- Email: pietro_cam@hotmail.com

Progetto realizzato a scopo formativo e di portfolio.
