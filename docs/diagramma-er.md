# Diagramma ER

Le tabelle del database e le relazioni tra loro, disegnate con Mermaid in sette diagrammi (GitHub li mostra come immagini). I diagrammi descrivono lo schema creato dalle migrazioni Flyway `V1`-`V14`: 30 tabelle e 36 chiavi esterne. Dove una colonna è un riferimento a un'altra tabella senza vincolo nel database, la relazione è disegnata tratteggiata e dichiarata come tale.

Una versione a colori, con figure per dominio, le viste di Power BI e i punti deboli, è nella pagina [diagramma-er-progetto.html](diagramma-er-progetto.html): si apre nel browser dopo il clone, perché GitHub ne mostra solo il sorgente.

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati). Il contesto (livelli, viste, origine dei dati) è in [architettura-e-dati.md](architettura-e-dati.md).

## 1. Panoramica

### Come si leggono i diagrammi

- Ogni riquadro è una tabella; `PK` indica la chiave primaria, `FK` una colonna con chiave esterna dichiarata. Le colonne sono tutte, tipo semplificato (senza lunghezza).
- Linea continua: chiave esterna dichiarata nel database. Linea tratteggiata: riferimento senza vincolo.
- Il lato del genitore è `||` (obbligatorio) se la colonna della chiave esterna è `NOT NULL`, `|o` (facoltativo) se ammette `NULL`. Il lato del figlio è `o{` (zero o più); per `pos_terminal` è `o|` perché `store_id` è unico (un terminale per negozio).
- Le tabelle compaiono in più diagrammi (per esempio `store`): ogni diagramma mostra un gruppo, non l'intero schema, e sotto ognuno la tabella elenca le tabelle comparse per la prima volta.

### 1.1 Rete e catalogo

```mermaid
erDiagram
    district ||--o{ store : "raggruppa"
    category ||--o{ product : "classifica"
    product ||--o{ product_variant : "ha varianti"
    store ||--o{ store_assortment : "assortimento"
    product ||--o{ store_assortment : "in assortimento"
    store ||--o{ monthly_target : "ha obiettivo"
    district {
        bigint id PK
        varchar code
        varchar name
        varchar manager
    }
    store {
        bigint id PK
        varchar code
        varchar name
        varchar city
        varchar province
        bigint district_id FK
        int sqm
        date opened_on
        tinyint active
        varchar channel
    }
    category {
        bigint id PK
        varchar name
    }
    product {
        bigint id PK
        varchar sku
        varchar name
        bigint category_id FK
        decimal list_price
        decimal unit_cost
        varchar brand
        varchar subcategory
        varchar season
        date launch_date
        varchar status
    }
    product_variant {
        bigint id PK
        bigint product_id FK
        varchar sku
        char ean
        varchar size_label
        varchar color
    }
    store_assortment {
        bigint store_id PK, FK
        bigint product_id PK, FK
    }
    monthly_target {
        bigint store_id PK, FK
        date target_month PK
        decimal target_amount
    }
    dim_date {
        int date_key PK
        date date_value
        int year_number
        int quarter_number
        int month_number
        varchar month_name
        varchar month_label
        date month_start
        int weekday_number
        varchar weekday_name
        tinyint is_weekend
    }
```

Il catalogo è `category` -> `product` -> `product_variant` (taglia e colore, con EAN unico); `store_assortment` dice quali articoli ha ogni negozio. `store` appartiene a un distretto e comprende anche il negozio online, distinto dalla colonna `channel`. `dim_date` non ha chiavi esterne: le vendite si collegano al calendario per data, non per chiave (vedi la vista `v_dim_date` in [architettura-e-dati.md](architettura-e-dati.md)).

| Tabella | Chiave primaria | Contiene | Creata in |
|---|---|---|---|
| `district` | `id` | distretti commerciali | V1 |
| `store` | `id` | punti vendita e canale online (colonna `channel`) | V1 |
| `category` | `id` | categorie merceologiche | V1 |
| `product` | `id` | articoli del catalogo | V1 |
| `product_variant` | `id` | varianti taglia e colore con EAN | V5 |
| `store_assortment` | `store_id, product_id` | articoli assortiti per negozio | V5 |
| `monthly_target` | `store_id, target_month` | obiettivo di fatturato per negozio e mese | V1 |
| `dim_date` | `date_key` | calendario, una riga per giorno | V1 |

### 1.2 Vendite e resi

```mermaid
erDiagram
    product ||--o{ product_variant : "ha varianti"
    store ||--o{ sales_transaction : "emesso da"
    customer |o--o{ sales_transaction : "acquista"
    store ||--o{ sale : "vende in"
    product ||--o{ sale : "riga di"
    sales_transaction ||--o{ sale : "compone"
    product_variant |o--o{ sale : "taglia e colore"
    store ||--o{ sales_return : "reso in"
    product_variant ||--o{ sales_return : "reso di"
    sale ||..o{ sales_return : "reso della riga (sale_id)"
    store {
        bigint id PK
        varchar code
        varchar name
        varchar city
        varchar province
        bigint district_id FK
        int sqm
        date opened_on
        tinyint active
        varchar channel
    }
    product {
        bigint id PK
        varchar sku
        varchar name
        bigint category_id FK
        decimal list_price
        decimal unit_cost
        varchar brand
        varchar subcategory
        varchar season
        date launch_date
        varchar status
    }
    product_variant {
        bigint id PK
        bigint product_id FK
        varchar sku
        char ean
        varchar size_label
        varchar color
    }
    customer {
        bigint id PK
        varchar first_name
        varchar last_name
        varchar email
        varchar address_line
        varchar postal_code
        varchar city
        varchar province
        tinyint privacy_consent
        varchar loyalty_card
        datetime created_at
    }
    sales_transaction {
        bigint id PK
        bigint store_id FK
        varchar channel
        varchar transaction_number
        date business_date
        datetime created_at
        varchar register_code
        varchar operator_code
        bigint customer_id FK
        varchar payment_method
        varchar status
        varchar source
        int units
        decimal total_amount
    }
    sale {
        bigint id PK
        date sale_date
        bigint store_id FK
        bigint product_id FK
        int quantity
        decimal unit_price
        decimal amount
        decimal cost_amount
        bigint transaction_id FK
        bigint variant_id FK
        decimal list_price
        decimal discount_amount
        varchar price_reason
        smallint line_no
    }
    sales_return {
        bigint id PK
        bigint sale_id
        date sale_date
        date return_date
        bigint store_id FK
        varchar channel
        bigint variant_id FK
        int quantity
        decimal amount
        varchar reason
    }
```

Il centro è `sale`: ogni riga appartiene a uno scontrino (`sales_transaction`, obbligatorio), a un negozio e a un articolo; la variante è facoltativa. Lo scontrino può non avere un cliente (`customer_id` facoltativo). `sales_return` punta a `sale` con `sale_id`, ma senza vincolo (linea tratteggiata).

| Tabella | Chiave primaria | Contiene | Creata in |
|---|---|---|---|
| `customer` | `id` | clienti con carta fedeltà | V5 |
| `sales_transaction` | `id` | scontrini, di negozio e online | V5 |
| `sale` | `id` | righe di vendita (una riga per articolo e scontrino) | V1 |
| `sales_return` | `id` | resi di una riga di vendita | V9 |

### 1.3 Cassa, carrelli e pagamenti

```mermaid
erDiagram
    store ||--o{ sales_transaction : "emesso da"
    customer |o--o{ sales_transaction : "acquista"
    store ||--o| pos_terminal : "installato in"
    store ||--o{ checkout : "aperto in"
    sales_transaction |o--o{ checkout : "diventa"
    pos_terminal |o--o{ checkout : "passa da"
    checkout ||--o{ checkout_line : "contiene"
    product ||--o{ checkout_line : "articolo"
    product_variant |o--o{ checkout_line : "variante"
    checkout |o--o{ payment : "paga"
    sales_transaction |o--o{ payment : "salda"
    pos_terminal |o--o{ payment : "letto da"
    product ||--o{ product_variant : "ha varianti"
    customer ||..o{ checkout : "cliente (customer_id)"
    web_session ||..o{ checkout : "sessione web (web_session_id)"
    store {
        bigint id PK
        varchar code
        varchar name
        varchar city
        varchar province
        bigint district_id FK
        int sqm
        date opened_on
        tinyint active
        varchar channel
    }
    customer {
        bigint id PK
        varchar first_name
        varchar last_name
        varchar email
        varchar address_line
        varchar postal_code
        varchar city
        varchar province
        tinyint privacy_consent
        varchar loyalty_card
        datetime created_at
    }
    sales_transaction {
        bigint id PK
        bigint store_id FK
        varchar channel
        varchar transaction_number
        date business_date
        datetime created_at
        varchar register_code
        varchar operator_code
        bigint customer_id FK
        varchar payment_method
        varchar status
        varchar source
        int units
        decimal total_amount
    }
    pos_terminal {
        bigint id PK
        varchar code
        bigint store_id FK
        tinyint active
        datetime created_at
    }
    checkout {
        char id PK
        bigint store_id FK
        varchar channel
        date business_date
        datetime created_at
        varchar register_code
        varchar operator_code
        bigint customer_id
        char web_session_id
        decimal total_amount
        varchar status
        bigint transaction_id FK
        datetime updated_at
        bigint terminal_id FK
        datetime expires_at
    }
    checkout_line {
        char checkout_id PK, FK
        int line_no PK
        bigint product_id FK
        bigint variant_id FK
        int quantity
        decimal list_price
        decimal unit_price
        decimal amount
        decimal cost_amount
        decimal discount_amount
        varchar price_reason
    }
    payment {
        bigint id PK
        char checkout_id FK
        bigint transaction_id FK
        varchar method
        decimal amount
        varchar outcome
        varchar provider_reference
        varchar decline_reason
        decimal cash_received
        decimal change_given
        datetime created_at
        bigint terminal_id FK
        varchar read_mode
        varchar auth_code
        tinyint pin_verified
    }
    product {
        bigint id PK
        varchar sku
        varchar name
        bigint category_id FK
        decimal list_price
        decimal unit_cost
        varchar brand
        varchar subcategory
        varchar season
        date launch_date
        varchar status
    }
    product_variant {
        bigint id PK
        bigint product_id FK
        varchar sku
        char ean
        varchar size_label
        varchar color
    }
    web_session {
        char id PK
        datetime started_at
        date business_date
        varchar user_agent
    }
```

`checkout` è il carrello; diventa scontrino (`transaction_id`) solo dopo un pagamento riuscito, per questo il riferimento è facoltativo. `payment` può riferirsi al carrello e allo scontrino, entrambi facoltativi nello schema, e al terminale POS che ha letto la carta. `customer_id` e `web_session_id` di `checkout` sono riferimenti senza vincolo (linee tratteggiate).

| Tabella | Chiave primaria | Contiene | Creata in |
|---|---|---|---|
| `pos_terminal` | `id` | terminali POS, uno per negozio | V10 |
| `checkout` | `id` | carrelli in corso o conclusi | V5 |
| `checkout_line` | `checkout_id, line_no` | righe del carrello | V5 |
| `payment` | `id` | tentativi e esiti di pagamento | V5 |
| `web_session` | `id` | sessioni del negozio online | V5 |

### 1.4 Sessioni web e ingressi

```mermaid
erDiagram
    web_session ||--o{ web_event : "eventi"
    store ||--o{ store_traffic : "ingressi"
    product ||..o{ web_event : "prodotto visto (product_id)"
    store {
        bigint id PK
        varchar code
        varchar name
        varchar city
        varchar province
        bigint district_id FK
        int sqm
        date opened_on
        tinyint active
        varchar channel
    }
    product {
        bigint id PK
        varchar sku
        varchar name
        bigint category_id FK
        decimal list_price
        decimal unit_cost
        varchar brand
        varchar subcategory
        varchar season
        date launch_date
        varchar status
    }
    web_session {
        char id PK
        datetime started_at
        date business_date
        varchar user_agent
    }
    web_event {
        bigint id PK
        char session_id FK
        varchar event_type
        bigint product_id
        datetime occurred_at
    }
    web_funnel_daily {
        date business_date PK
        int sessions
        int product_views
        int add_to_cart
        int checkouts
        int payments
        int orders
    }
    store_traffic {
        bigint store_id PK, FK
        date business_date PK
        tinyint hour_of_day PK
        int visitors
    }
```

`web_event` registra gli eventi di una sessione; il suo `product_id` è facoltativo e senza vincolo. `store_traffic` conta gli ingressi per negozio, giorno e ora (chiave composta). `web_funnel_daily` è una tabella di aggregazione per giorno, senza chiavi esterne.

| Tabella | Chiave primaria | Contiene | Creata in |
|---|---|---|---|
| `web_event` | `id` | eventi di navigazione | V5 |
| `web_funnel_daily` | `business_date` | funnel online aggregato per giorno | V5 |
| `store_traffic` | `store_id, business_date, hour_of_day` | ingressi per negozio, giorno e ora | V5 |

### 1.5 Import e magazzino

```mermaid
erDiagram
    store |o--o{ import_batch : "file di"
    import_batch ||--o{ import_rejection : "scarti"
    store ||--o{ stock_snapshot : "giacenza di"
    product_variant ||--o{ stock_snapshot : "giacenza di"
    store ||--o{ sales_return : "reso in"
    product_variant ||--o{ sales_return : "reso di"
    store ||--o{ assortment_proposal : "proposta per"
    product ||--o{ assortment_proposal : "proposta su"
    product_variant |o--o{ assortment_proposal : "riordino di"
    store ||--o{ season_balance : "bilancio di"
    store {
        bigint id PK
        varchar code
        varchar name
        varchar city
        varchar province
        bigint district_id FK
        int sqm
        date opened_on
        tinyint active
        varchar channel
    }
    product_variant {
        bigint id PK
        bigint product_id FK
        varchar sku
        char ean
        varchar size_label
        varchar color
    }
    import_batch {
        bigint id PK
        varchar file_name
        char file_hash
        bigint store_id FK
        date business_date
        int rows_loaded
        int rows_rejected
        datetime imported_at
        varchar file_type
        varchar status
        int rows_read
        int rows_duplicate
        int rows_updated
        int transactions_loaded
        int duration_ms
        varchar imported_by
        varchar message
    }
    import_rejection {
        bigint id PK
        bigint batch_id FK
        int line_number
        varchar reason
        varchar content
    }
    sample_data_run {
        bigint id PK
        bigint seed
        double scale
        date start_date
        date end_date
        bigint transactions
        bigint sale_rows
        datetime generated_at
    }
    stock_snapshot {
        date snapshot_date PK
        bigint store_id PK, FK
        bigint variant_id PK, FK
        int on_hand
    }
    sales_return {
        bigint id PK
        bigint sale_id
        date sale_date
        date return_date
        bigint store_id FK
        varchar channel
        bigint variant_id FK
        int quantity
        decimal amount
        varchar reason
    }
    assortment_proposal {
        date snapshot_date PK
        varchar action PK
        bigint store_id PK, FK
        varchar sku PK
        bigint product_id FK
        bigint variant_id FK
        date stock_date
        varchar priority
        int on_hand
        int order_quantity
        int discount_percent
        decimal discounted_price
        decimal tied_capital
        date apply_from
    }
    season_balance {
        date snapshot_date PK
        bigint store_id PK, FK
        varchar season PK
        varchar season_year
        varchar phase
        decimal revenue_to_date
        decimal cost_to_date
        decimal expected_revenue
        decimal season_margin_pct
        int outlet_pieces
    }
    product {
        bigint id PK
        varchar sku
        varchar name
    }
```

`import_batch` registra ogni file caricato (la colonna `file_hash` è unica: lo stesso file non entra due volte); `import_rejection` conserva le righe scartate. `stock_snapshot` ha chiave composta (giorno, negozio, variante). `sample_data_run` è isolata: ricorda i parametri dell'ultima generazione. `assortment_proposal` e `season_balance` (V14) sono la fotografia giornaliera del motore di assortimento, per Power BI: l'applicazione le riempie dopo giacenze e resi e conserva le ultime 90 giornate. `variant_id` è valorizzato solo per il riordino, perché lo sconto vale per l'articolo intero.

| Tabella | Chiave primaria | Contiene | Creata in |
|---|---|---|---|
| `import_batch` | `id` | file caricati e relativo esito | V5 |
| `import_rejection` | `id` | righe scartate di un file | V8 |
| `sample_data_run` | `id` | esecuzioni del generatore di dati | V5 |
| `stock_snapshot` | `snapshot_date, store_id, variant_id` | giacenza per giorno, negozio e variante | V9 |
| `assortment_proposal` | `snapshot_date, action, store_id, sku` | proposte di riordino e di sconto del giorno | V14 |
| `season_balance` | `snapshot_date, store_id, season` | margine di stagione e residuo per l'outlet | V14 |

### 1.6 Previsioni e meteo

```mermaid
erDiagram
    store ||--o{ forecast : "previsione per"
    forecast_run ||--o{ forecast : "prodotta da"
    store {
        bigint id PK
        varchar code
        varchar name
        varchar city
        varchar province
        bigint district_id FK
        int sqm
        date opened_on
        tinyint active
        varchar channel
    }
    forecast_run {
        bigint id PK
        varchar run_type
        date origin_date
        datetime started_at
        varchar requested_by
        int forecast_rows
        int model_rows
        int skipped_rows
        varchar weather_status
        date weather_until
        varchar serving_status
        varchar note
    }
    forecast {
        bigint store_id PK, FK
        date forecast_date PK
        varchar measure PK
        decimal forecast_value
        varchar forecast_source
        decimal reference_value
        decimal model_value
        varchar model_variant
        tinyint horizon_days
        date origin_date
        varchar weather_source
        decimal actual_value
        decimal deviation
        decimal deviation_pct
        bigint run_id FK
    }
    weather_daily {
        varchar province PK
        date weather_date PK
        decimal temp_min
        decimal temp_max
        decimal rain_mm
        varchar category
        varchar source
    }
```

`forecast` ha chiave composta (negozio, giorno, misura) e un riferimento obbligatorio all'esecuzione che l'ha prodotta. `weather_daily` ha chiave (provincia, giorno) e non ha vincoli: la provincia corrisponde a `store.province` per convenzione, non per chiave esterna, e il codice legge il meteo cercandolo per provincia.

| Tabella | Chiave primaria | Contiene | Creata in |
|---|---|---|---|
| `forecast_run` | `id` | esecuzioni delle previsioni | V12 |
| `forecast` | `store_id, forecast_date, measure` | valori previsti per negozio, giorno e misura | V12 |
| `weather_daily` | `province, weather_date` | meteo per provincia e giorno | V11 |

### 1.7 Registro d'uso dell'assistente

```mermaid
erDiagram
    assistant_usage_log {
        bigint id PK
        datetime logged_at
        varchar user_role
        varchar user_name
        varchar mode
        varchar sources
        varchar tools
        smallint external_calls
        varchar outcome
        boolean flag_active
    }
```

`assistant_usage_log` (V13, fase 15) è una tabella di sola registrazione, senza legami con le altre: una riga per ogni domanda alla chat di prova con fonti esterne, anche quando l'interruttore è spento (`outcome = BLOCCATO_FLAG`). Non contiene il testo delle domande né delle risposte né contenuti esterni; `user_name` è valorizzato solo se la persona ha dato il consenso nella pagina Assistente, altrimenti è `NULL`. `sources` contiene solo i domini consultati.

| Tabella | Chiave primaria | Contiene | Creata in |
|---|---|---|---|
| `assistant_usage_log` | `id` | uso della chat di prova: ruolo, modalità, fonti (dominio), strumenti, esito, stato dell'interruttore | V13 |

### 1.8 Relazioni dichiarate e relazioni solo logiche

| Colonna | Punta a | Vincolo nel database | Dove è usata |
|---|---|---|---|
| `sales_return.sale_id` | `sale.id` | no (unica, `uk_return_sale`) | resi, ricalcolati dopo ogni generazione |
| `checkout.customer_id` | `customer.id` | no | cliente del carrello |
| `checkout.web_session_id` | `web_session.id` | no | collega il carrello alla sessione web |
| `web_event.product_id` | `product.id` | no | prodotto visto o aggiunto al carrello |
| `weather_daily.province` | `store.province` | no | meteo per provincia del negozio |

## 2. Decisioni e motivi

- **Una riga di vendita appartiene sempre a uno scontrino.** La migrazione `V5` ha trasformato le vendite esistenti in scontrini di una riga e solo dopo ha reso `sale.transaction_id` obbligatorio con la chiave esterna. Il commento nella migrazione lo dice: da quel punto nessuna riga può esistere senza scontrino e senza prezzo di listino. La variante resta facoltativa nello schema.
- **Il carrello è separato dallo scontrino.** `checkout` e `checkout_line` vivono finché il pagamento non si conclude; lo scontrino nasce solo con l'esito positivo. Così un pagamento rifiutato o scaduto non lascia vendite nei KPI (stati e tempi in [negozio-online-e-pagamenti.md](negozio-online-e-pagamenti.md)).
- **`sales_return.sale_id` non ha vincolo.** Lo dichiara il commento di `V9`: il generatore dei dati di esempio svuota e ricrea le vendite, e i resi sono ricalcolati subito dopo; con una chiave esterna bisognerebbe cancellare prima i resi. È l'unico vincolo omesso di cui una migrazione scrive il motivo.
- **Riferimenti senza vincolo di `checkout` e `web_event`.** Nelle migrazioni non c'è un commento che ne spieghi il motivo; il fatto è dichiarato qui perché chi legge lo schema non deve scoprirlo da solo. Conseguenza: il database non impedisce un `customer_id` inesistente.
- **Un terminale POS per negozio.** `pos_terminal.store_id` è unico (`uk_pos_terminal_store`) e anche il codice del terminale lo è.
- **Le unicità fanno da difesa contro i doppioni.** `uk_payment_reference` (riferimento del pagamento), `uk_transaction_number` (numero scontrino), `uk_import_hash` (file già importato), `uk_sale_transaction_line` (riga dentro lo scontrino), `uk_return_sale` (un solo reso per riga). Rendono ripetibili senza danni un callback di pagamento o un reimport.
- **`ON DELETE CASCADE` solo su `forecast.store_id`.** La migrazione non ne scrive il motivo; è coerente con il fatto che le previsioni sono dati derivati. Tutte le altre chiavi esterne non cancellano a cascata.
- **`checkout.id` e `web_session.id` sono `CHAR(36)`**; gli altri identificativi sono interi autoincrementali.

## 3. Come si verifica

I diagrammi sono stati prodotti da uno script che legge le migrazioni, non disegnati a mano. Per ripetere il controllo:

| Controllo | Comando o procedura | Esito atteso |
|---|---|---|
| Numero di chiavi esterne nelle migrazioni | `Select-String -Path src\main\resources\db\migration\V*.sql -Pattern 'FOREIGN KEY' \| Measure-Object` | 36 |
| Chiavi esterne nel database in esecuzione | `SELECT TABLE_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA = 'retail_analytics' AND REFERENCED_TABLE_NAME IS NOT NULL;` | stesse 36 coppie dei diagrammi (il nome dello schema è quello di `compose.yaml`) |
| Documenti allineati alle migrazioni | `python scripts/prove/verifica_er.py` dalla radice del progetto (non legge il database) | codice 0 e «Allineato: 30 tabelle, 36 chiavi esterne, 4 relazioni logiche»; con una migrazione nuova non ancora disegnata elenca le divergenze (codice 1) |
| Struttura di una tabella | `SHOW CREATE TABLE sale;` | colonne e vincoli come nel riquadro |
| Schema e migrazioni allineati | all'avvio, `ddl-auto=validate` e Flyway | l'app parte senza errori |

Cosa è stato verificato nella scrittura di questa pagina: lo script ha letto `V1`-`V14` (con `ALTER TABLE` e `MODIFY`, come quello di `V5` su `sale.transaction_id`), ha trovato 30 tabelle e 36 chiavi esterne, e il conteggio coincide con quello di una ricerca testuale di `FOREIGN KEY`. Le obbligatorietà dei lati dei diagrammi vengono dalla nullabilità delle colonne.

## 4. Limiti dichiarati

- **I diagrammi vengono dalle migrazioni, non da un database acceso.** Il confronto con `information_schema` (seconda riga della tabella sopra) non è stato eseguito da chi ha scritto questa pagina: l'ambiente di scrittura non aveva Docker. Va fatto una volta sul proprio database.
- **Il rendering Mermaid non è stato visto.** La sintassi è quella standard di `erDiagram`; GitHub la mostra, ma l'aspetto finale (soprattutto dei diagrammi più larghi, quelli di cassa e di vendite) non è stato controllato a occhio.
- **Le viste non sono disegnate.** Le viste di Power BI (`v_dim_*`, `v_fact_*`) e `v_giacenza_variante` sono in [architettura-e-dati.md](architettura-e-dati.md); gli indici sono citati solo quando servono a una decisione.
- **Tipi semplificati.** Lunghezza, precisione dei decimali e valori predefiniti sono nei file di migrazione.
- **Le cardinalità sono minime.** Dicono se il riferimento è obbligatorio e se è unico, non regole di dominio: per esempio un carrello pagato ha uno scontrino, ma lo schema non lo impone.
- **Il nome dello schema dipende dall'installazione.** La query di verifica usa `retail_analytics`; chi ha cambiato il nome del database deve adattarla.
- **Lo script di verifica controlla poco.** `scripts/prove/verifica_er.py` confronta solo tabelle, chiavi esterne, relazioni logiche e i totali scritti nelle frasi. Non guarda colonne, tipi, viste né i colori dei domini nella pagina HTML, e una tabella nuova va classificata a mano.
