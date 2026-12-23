# Architettura e dati

Come è fatta l'applicazione, dove stanno i dati e perché lo schema è fatto così. La pagina descrive la struttura che si vede nel codice e nelle migrazioni; i numeri dei KPI sono in [kpi.md](kpi.md), il negozio online in [negozio-online-e-pagamenti.md](negozio-online-e-pagamenti.md), le protezioni in [sicurezza.md](sicurezza.md), le previsioni in [previsioni.md](previsioni.md); le relazioni tra le tabelle, disegnate, in [diagramma-er.md](diagramma-er.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### I pezzi

```mermaid
flowchart LR
    subgraph Client
        R["React SPA"]
        T["Pagine Thymeleaf"]
        P["Power BI Desktop"]
        N["n8n (facoltativo)"]
    end

    subgraph App["Spring Boot :8081"]
        API["api/ - REST /api/v1"]
        WEB["web/ - pagine HTML"]
        SVC["service/ - regole"]
        REPO["repository/ - JPA e JdbcClient"]
    end

    DB[("MySQL 9<br/>retail_analytics")]
    PAY["Simulatore di pagamento :8090"]
    POS["Terminale POS :8091"]
    TFS["TensorFlow Serving :8501"]

    R --> API
    T --> WEB
    N --> API
    P -- "connettore Web" --> API
    P -- "utente di sola lettura" --> DB
    API --> SVC
    WEB --> SVC
    SVC --> REPO
    REPO --> DB
    SVC -- "previsioni" --> TFS
    PAY -- "notifica firmata" --> API
    POS -- "notifica firmata" --> API
```

Un solo processo Java (Spring Boot, porta 8081) serve le API REST, le pagine Thymeleaf e la SPA React compilata. Fuori dal processo stanno il database, i due simulatori di pagamento e, se serve, TensorFlow Serving. L'ambiente di sviluppo di chi ha scritto il progetto aggiunge n8n e Power BI; chi clona il repository non ne ha bisogno (vedi le pagine sulle automazioni, quando saranno pubblicate).

### Gli strati del codice

| Strato | Pacchetto | Responsabilità |
| --- | --- | --- |
| API REST | `api/` | Controller, DTO in ingresso e in uscita, traduzione degli errori in `ProblemDetail` |
| Pagine HTML | `web/` | Controller MVC e form Thymeleaf |
| Servizi | `service/`, `shop/`, `assistant/`, `forecast/` | Regole di business, transazioni, negozio online, assistente, previsioni |
| Accesso ai dati | `repository/` | Spring Data JPA per il CRUD, SQL esplicito con `JdbcClient` per i KPI |
| Dominio e contratti | `domain/`, `dto/` | Entità JPA e record con le regole di validazione |
| Dati di esempio | `generator/`, `imports/` | Generatore deterministico e import dei file dei negozi |
| Sicurezza | `security/`, `config/SecurityConfig.java` | Ruoli, chiavi tecniche, CSRF, controllo dei segreti all'avvio |

### I dati

Lo schema è governato da Flyway: le migrazioni stanno in `src/main/resources/db/migration` (da `V1` a `V14`, più la migrazione ripetibile `R__vista_giacenze.sql`).

| Gruppo | Tabelle | A che cosa servono |
| --- | --- | --- |
| Anagrafiche | `district`, `store`, `category`, `product`, `product_variant`, `store_assortment` | Rete dei negozi, catalogo, varianti (taglia) e assortimento per negozio |
| Vendite di riga | `sale`, `monthly_target`, `dim_date` | Una riga per articolo venduto, obiettivi mensili, calendario |
| Scontrini e negozio online | `customer`, `sales_transaction`, `checkout`, `checkout_line`, `payment`, `store_traffic`, `web_session`, `web_event`, `web_funnel_daily`, `pos_terminal` | Scontrino per canale, carrello e pagamento, ingressi dei negozi, funnel online, terminale POS |
| Import | `import_batch`, `import_rejection`, `sample_data_run` | Registro dei file elaborati, scarti motivati, esecuzioni del generatore |
| Magazzino | `stock_snapshot`, `sales_return` | Giacenze settimanali e resi |
| Assortimento | `assortment_proposal`, `season_balance` | Fotografia giornaliera di proposte e margine di stagione, per Power BI |
| Previsioni | `weather_daily`, `forecast`, `forecast_run` | Meteo, valori previsti, esecuzioni |
| Registro d'uso | `assistant_usage_log` | Una riga per domanda alla chat di prova con fonti esterne: ruolo, fonti (dominio), strumenti, esito; mai il testo |

Per Power BI e per le analisi esistono viste a stella: `v_dim_date`, `v_dim_store`, `v_dim_product`, `v_dim_channel`, `v_fact_sales`, `v_fact_target`, `v_fact_transaction`, `v_fact_traffic`, `v_fact_web_funnel`, `v_fact_forecast`, `v_fact_stock`, `v_fact_return`, `v_fact_assortment`, `v_fact_season_balance`, più `v_giacenza_variante` per le giacenze (usata dall'applicazione).

### Da dove vengono i dati

Due fonti, con la stessa struttura:

- **Migrazioni `V2` e `V3`**: un campione piccolo e deterministico (3 distretti, 12 negozi, 6 categorie, 24 prodotti), sufficiente per partire e per i test.
- **Generatore** (`generator/`): con `retail.generator.enabled=true` (profilo `dev`, impostazione predefinita) sostituisce il campione con circa 2.500 articoli, circa 12.000 varianti e lo storico di scontrini, ingressi e funnel online. Il campione caricato da Flyway (migrazione `V3`) ha circa 35.000 righe di vendita; lo storico generato circa 1,8 milioni (1.844.841 l'8/12/2026). Seme, data iniziale e scala si cambiano in `application-dev.properties`.

Il generatore è deterministico: con lo stesso seme produce gli stessi dati, quindi le demo e i test sono riproducibili.

## 2. Decisioni e motivi

| Decisione | Motivo |
| --- | --- |
| **Schema solo con migrazioni Flyway**, `ddl-auto=validate` | Ogni modifica allo schema è versionata e rivedibile; Hibernate non cambia mai il database, controlla soltanto che le entità corrispondano |
| **JPA per il CRUD, SQL esplicito per i KPI** | Le aggregazioni con join e raggruppamenti sono più leggibili e controllabili in SQL che in JPQL; l'ottimizzazione (indici, `FORCE INDEX`) si vede nel testo della query |
| **DTO come record separati dalle entità** | Il contratto delle API non cambia se cambia il modello JPA; le regole di validazione stanno nei record |
| **Una sola fonte per i calcoli** | Dashboard Thymeleaf, SPA React e connettore Web di Power BI usano le stesse query di `KpiRepository` |
| **Indice di copertura `ix_sale_kpi`** (data, negozio, prodotto, quantità, importo, costo) | Le query dei KPI leggono solo l'indice, senza toccare la tabella; è stato aggiunto in `V7` dopo aver misurato i tempi |
| **Anti-duplicato con chiave unica** (`uk_sale_transaction_line`) | Reimportare un file non scrive due volte le stesse righe: lo garantisce il database, non solo il codice |
| **Viste a stella separate dalle tabelle** | Power BI legge un modello stabile e un utente MySQL con il solo `SELECT`; le tabelle possono cambiare senza rompere i report |
| **Dati deterministici e generati** | Nessun dato reale o personale nel repository; chiunque ottiene gli stessi numeri; i test di integrazione sono ripetibili |
| **Un solo processo per API, pagine e SPA** | Meno parti da avviare per chi clona; la separazione resta nel codice per pacchetti |

## 3. Come si verifica

| Che cosa | Come |
| --- | --- |
| Lo schema coincide con le entità | All'avvio `ddl-auto=validate` fallisce se non coincidono |
| Le migrazioni sono state applicate | Tabella `flyway_schema_history` nel database, una riga per migrazione con esito |
| Le tabelle e le viste elencate qui esistono | `SHOW FULL TABLES;` sul database `retail_analytics` |
| Gli indici dei KPI esistono | `SHOW INDEX FROM sale;` deve mostrare `ix_sale_kpi` e `uk_sale_transaction_line` |
| Il generatore è deterministico | Test `SampleDataGeneratorIT` e `SampleDataModelTest` |
| L'import non duplica | Test `ImportIT`, `SalesFileParserTest` |
| I contratti delle API | Swagger UI su `/swagger-ui.html` (richiede un utente MANAGER o ADMIN) |
| Tutto insieme | `mvnw verify` esegue test unitari e di integrazione (questi ultimi usano Testcontainers con `mysql:9` e quindi Docker) |

## 4. Limiti dichiarati

- **Giacenze e resi sono simulati** dalle vendite (classe `DatiAssortimento`), non movimentati da arrivi, trasferimenti e inventari. Servono a mostrare le analisi, non sono dati di magazzino reali.
- **Resi non gestiti nei file dei negozi**: nei file le quantità sono solo positive.
- **Import sincrono**: la risposta arriva a file elaborati. Con volumi molto maggiori servirebbe una coda di lavoro.
- **CAP, città e provincia sono controllati uno per uno**, non tra loro.
- **Canale TheLook fittizio**, in uno schema separato: importi in dollari letti come euro e conversioni molto alte, perché il dataset è sintetico.
- **Un solo database**: non c'è separazione fra database operativo e database analitico; i KPI interrogano le stesse tabelle del CRUD, con indici dedicati.
- **Nessuna partizione né archiviazione** delle tabelle delle vendite: con la scala predefinita le prestazioni sono buone, non è stato misurato un volume molto maggiore.
