# Dizionario dati del modello a stella

Le viste `v_*` sono il contratto tra il database MySQL e Power BI: appiattiscono le tabelle normalizzate in dimensioni e fatti, con le chiavi già pronte per le relazioni. Questa pagina elenca, per ogni vista, le colonne, il loro significato e la tabella da cui arrivano. Le definizioni sono quelle delle migrazioni Flyway (`src/main/resources/db/migration`); se una vista cambia, cambia anche questa pagina.

## 1. Panoramica

Le linee del diagramma uniscono le colonne con lo stesso nome: sono le chiavi con cui le viste si possono collegare, non le relazioni definite nel file `.pbix`.

```mermaid
erDiagram
    v_dim_date ||--o{ v_fact_sales : date_key
    v_dim_date ||--o{ v_fact_target : date_key
    v_dim_date ||--o{ v_fact_transaction : date_key
    v_dim_date ||--o{ v_fact_traffic : date_key
    v_dim_date ||--o{ v_fact_web_funnel : date_key
    v_dim_store ||--o{ v_fact_sales : store_key
    v_dim_store ||--o{ v_fact_target : store_key
    v_dim_store ||--o{ v_fact_transaction : store_key
    v_dim_store ||--o{ v_fact_traffic : store_key
    v_dim_product ||--o{ v_fact_sales : product_key
    v_dim_channel ||--o{ v_dim_store : channel_code
    v_fact_transaction ||--o{ v_fact_sales : transaction_key
    v_dim_date ||--o{ v_fact_forecast : date_key
    v_dim_date ||--o{ v_fact_stock : date_key
    v_dim_date ||--o{ v_fact_return : date_key
    v_dim_date ||--o{ v_fact_assortment : date_key
    v_dim_date ||--o{ v_fact_season_balance : date_key
    v_dim_store ||--o{ v_fact_forecast : store_key
    v_dim_store ||--o{ v_fact_stock : store_key
    v_dim_store ||--o{ v_fact_return : store_key
    v_dim_store ||--o{ v_fact_assortment : store_key
    v_dim_store ||--o{ v_fact_season_balance : store_key
    v_dim_product ||--o{ v_fact_stock : product_key
    v_dim_product ||--o{ v_fact_return : product_key
    v_dim_product ||--o{ v_fact_assortment : product_key
```

| Vista | Ruolo | Granularità (una riga è…) |
| --- | --- | --- |
| `v_dim_date` | dimensione | un giorno di calendario |
| `v_dim_store` | dimensione | un negozio, compreso il negozio online (canale `ONLINE`) |
| `v_dim_product` | dimensione | un articolo (con la sua categoria) |
| `v_dim_channel` | dimensione | un canale di vendita (due righe fisse: `STORE` e `ONLINE`) |
| `v_fact_sales` | fatto | una riga di scontrino: un articolo in una transazione |
| `v_fact_target` | fatto | l'obiettivo di un negozio per un mese |
| `v_fact_transaction` | fatto | una transazione completata (uno scontrino o un ordine) |
| `v_fact_traffic` | fatto | i visitatori di un negozio in una data e ora |
| `v_fact_web_funnel` | fatto | un giorno di funnel del negozio online (somma delle sessioni) |
| `v_fact_forecast` | fatto | la previsione di un negozio per un giorno e una misura |
| `v_fact_stock` | fatto | la giacenza di una variante in un negozio un lunedì |
| `v_fact_return` | fatto | un reso (un pezzo) |
| `v_fact_assortment` | fatto | una proposta di riordino o di sconto in una giornata |
| `v_fact_season_balance` | fatto | il bilancio di una stagione in un negozio in una giornata |

Convenzioni valide per tutte le viste:

- **Chiavi.** `date_key` è un intero nel formato `AAAAMMGG` (per esempio `20261120`); le chiavi `store_key`, `product_key`, `transaction_key` e `variant_key` sono gli `id` delle tabelle sorgente.
- **Importi.** Gli importi sono in euro; lo schema non ha una colonna per l'IVA, quindi la pagina non dice se siano al netto o al lordo.
- **Dati.** I dati sono sintetici: la fonte è descritta in [Architettura e dati](architettura-e-dati.md).
- **Vista in più.** `v_giacenza_variante` (giacenze per variante, definita in `R__vista_giacenze.sql`) non fa parte del modello Power BI: serve all'applicazione.

## 2. Dimensioni

### `v_dim_date`: calendario

Sorgente: tabella `dim_date`, una riga per giorno.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `date_key` | intero | Chiave nel formato `AAAAMMGG`; è la colonna di relazione con tutti i fatti |
| `date_value` | data | La data |
| `year_number` | intero | Anno |
| `quarter_number` | intero | Trimestre |
| `month_number` | intero | Mese, da 1 a 12 |
| `month_name` | testo (12) | Nome del mese |
| `month_label` | testo (7) | Etichetta del mese per assi e filtri |
| `month_start` | data | Primo giorno del mese |
| `weekday_number` | intero | Numero del giorno della settimana |
| `weekday_name` | testo (12) | Nome del giorno della settimana |
| `is_weekend` | 0/1 | 1 per i giorni di fine settimana |

Nel modello Power BI esiste anche una colonna calcolata nascosta, `Con vendite`, che segna i giorni con vendite: la usa la misura `Obiettivo al periodo` (vedi `powerbi/misure.dax`). Non fa parte della vista.

### `v_dim_store`: negozi

Sorgenti: `store` unita a `district`.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `store_key` | intero | Chiave del negozio (`store.id`) |
| `store_code` | testo (10) | Codice del negozio |
| `store_name` | testo (80) | Nome del negozio |
| `city` | testo (60) | Città |
| `province` | testo (2) | Sigla della provincia |
| `district_code` | testo (10) | Codice del distretto |
| `district_name` | testo (80) | Nome del distretto |
| `district_manager` | testo (80) | Responsabile del distretto |
| `sqm` | intero | Superficie in metri quadrati (alla base degli indicatori per metro quadro) |
| `opened_on` | data | Data di apertura |
| `active` | 0/1 | 1 se il negozio è attivo |
| `channel_code` | testo (10) | `STORE` per i negozi fisici, `ONLINE` per il negozio virtuale |

### `v_dim_product`: articoli

Sorgenti: `product` unita a `category`.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `product_key` | intero | Chiave dell'articolo (`product.id`) |
| `sku` | testo (20) | Codice articolo |
| `product_name` | testo (100) | Nome dell'articolo |
| `category_name` | testo (60) | Categoria |
| `list_price` | decimale (10,2) | Prezzo di listino |
| `unit_cost` | decimale (10,2) | Costo unitario |
| `brand` | testo (40) | Marchio (può essere vuoto) |
| `subcategory` | testo (60) | Sottocategoria (può essere vuota) |
| `season` | testo (12) | Stagione (può essere vuota) |
| `launch_date` | data | Data di lancio (può essere vuota) |
| `status` | testo (16) | Stato dell'articolo; il valore predefinito è `ATTIVO` |

### `v_dim_channel`: canali

Due righe fisse, senza tabella sorgente: `STORE` («Negozio») e `ONLINE` («Online»). Le colonne sono `channel_code` e `channel_name`.

## 3. Fatti

### `v_fact_sales`: righe di vendita

Sorgente: tabella `sale`. È la tabella dei fatti principale.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `sale_id` | intero | Identificativo della riga |
| `date_key` | intero | Data della vendita, formato `AAAAMMGG` |
| `store_key` | intero | Negozio |
| `product_key` | intero | Articolo |
| `quantity` | intero | Pezzi venduti |
| `unit_price` | decimale (10,2) | Prezzo unitario effettivo |
| `amount` | decimale (12,2) | Importo della riga (fatturato) |
| `cost_amount` | decimale (12,2) | Costo della riga |
| `margin_amount` | decimale | Margine in euro: `amount - cost_amount` (calcolato dalla vista) |
| `transaction_key` | intero | Transazione di appartenenza (`v_fact_transaction`) |
| `variant_key` | intero | Variante di taglia e colore, se nota |
| `list_price` | decimale (10,2) | Prezzo di listino al momento della vendita |
| `discount_amount` | decimale (12,2) | Sconto applicato; 0 se non c'è |

Il margine percentuale non è nella vista: lo calcola la misura DAX `Margine %`, come rapporto tra margine e fatturato.

### `v_fact_target`: obiettivi mensili

Sorgente: tabella `monthly_target`. Una riga per negozio e mese.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `store_key` | intero | Negozio |
| `date_key` | intero | Mese dell'obiettivo (data di `target_month`), formato `AAAAMMGG` |
| `target_amount` | decimale (12,2) | Obiettivo di fatturato del mese |

### `v_fact_transaction`: transazioni

Sorgente: `sales_transaction`, limitata alle transazioni con stato `COMPLETED`: le altre non compaiono.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `transaction_key` | intero | Identificativo della transazione |
| `date_key` | intero | Data commerciale, formato `AAAAMMGG` |
| `store_key` | intero | Negozio |
| `channel_code` | testo (10) | Canale: `STORE` o `ONLINE` |
| `hour_of_day` | intero | Ora di creazione della transazione, da 0 a 23 |
| `payment_method` | testo (10) | Metodo di pagamento (codice) |
| `source` | testo (10) | Origine della transazione (per esempio dato sintetico o inserito dal vivo) |
| `units` | intero | Pezzi della transazione |
| `total_amount` | decimale (12,2) | Totale della transazione |

### `v_fact_traffic`: ingressi in negozio

Sorgente: tabella `store_traffic`. Una riga per negozio, giorno e ora.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `store_key` | intero | Negozio |
| `date_key` | intero | Data, formato `AAAAMMGG` |
| `hour_of_day` | intero | Ora del giorno |
| `visitors` | intero | Visitatori contati nell'ora |

### `v_fact_web_funnel`: funnel del negozio online

Sorgenti: `web_funnel_daily` (conteggi giornalieri già aggregati) più il dettaglio di `web_session` e `web_event`, riportato a un conteggio per sessione. La vista somma le due fonti per giorno.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `date_key` | intero | Data, formato `AAAAMMGG` |
| `sessions` | intero | Sessioni di navigazione |
| `product_views` | intero | Sessioni con almeno un clic su un articolo |
| `add_to_cart` | intero | Sessioni con almeno un'aggiunta al carrello |
| `checkouts` | intero | Sessioni che hanno avviato il checkout |
| `payments` | intero | Sessioni che hanno avviato il pagamento |
| `orders` | intero | Sessioni che si sono concluse con un acquisto |

Ogni colonna conta le **sessioni** che hanno raggiunto quel passaggio: per questo i valori calano da `sessions` a `orders`.

### `v_fact_forecast`: previsioni (fase 16)

Sorgente: `forecast`. `measure` vale `vendite` (euro) o `ingressi` (visitatori): le due misure non si sommano.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `date_key`, `store_key` | intero | Giorno previsto e negozio |
| `forecast_value` | decimale | Valore previsto |
| `forecast_source` | testo | `modello` oppure `riferimento` |
| `reference_value`, `model_value`, `model_variant` | decimale, testo | Riferimento stagionale, risposta del modello e sua variante |
| `horizon_days`, `origin_date` | intero, data | Orizzonte e ultimo giorno usato dal calcolo |
| `weather_source` | testo | Valorizzata quando il modello usa il meteo |
| `actual_value`, `deviation` | decimale | Consuntivo e `consuntivo - previsto`, vuoti finché il giorno non è completo |

### `v_fact_stock`: giacenze del lunedì (fase 16)

Sorgente: `stock_snapshot` con `product_variant` e `product`. Dati **simulati**. È una fotografia: si somma fra negozi e articoli, non fra settimane.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `date_key`, `store_key`, `product_key`, `variant_key` | intero | Lunedì della rilevazione, negozio, articolo, variante |
| `size_label`, `color` | testo | Taglia e colore |
| `on_hand` | intero | Pezzi in giacenza |
| `stock_cost`, `stock_retail` | decimale | Giacenza al costo e al prezzo di listino |

### `v_fact_return`: resi (fase 16)

Sorgente: `sales_return` con `product_variant`. Dati **simulati**. `date_key` è la data del reso.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `date_key`, `store_key`, `product_key`, `variant_key` | intero | Data del reso, negozio, articolo, variante |
| `size_label`, `channel_code`, `reason` | testo | Taglia, canale, motivo (`TAGLIA`, `DIFETTO`, `RIPENSAMENTO`) |
| `sale_date` | data | Giorno della vendita resa |
| `quantity`, `amount` | intero, decimale | Pezzi e importo |

### `v_fact_assortment`: proposte di assortimento (fase 16)

Sorgente: `assortment_proposal`, riempita ogni giorno dal motore di assortimento. `action` vale `RIASSORTIMENTO` (riga per variante) o `SCONTO` (riga per articolo, senza variante, taglia e colore). Si conservano 90 giornate; `reason` è valorizzata solo nell'ultima.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `date_key`, `store_key`, `product_key`, `variant_key` | intero | Giornata, negozio, articolo, variante |
| `action`, `priority`, `season`, `phase`, `sku` | testo | Azione, urgenza, stagione, fase del calendario, codice |
| `on_hand`, `sold_8_weeks`, `coverage_weeks` | numero | Giacenza, venduto delle 8 settimane, copertura |
| `order_quantity` | intero | Pezzi da ordinare (riordino) |
| `discount_percent`, `list_price`, `discounted_price`, `margin_after_discount_pct` | numero | Sconto proposto, prezzi, margine sul costo dopo lo sconto |
| `tied_capital` | decimale | Giacenza valutata al costo |
| `apply_from`, `sales_week`, `stock_date` | data, intero, data | Da quando si applica, settimana dei saldi, lunedì della giacenza |

### `v_fact_season_balance`: margine di stagione e outlet (fase 16)

Sorgente: `season_balance`. Presente solo per le stagioni in pre-saldi, saldi od outlet. I margini sono percentuali **sul costo**.

| Colonna | Tipo | Significato |
| --- | --- | --- |
| `date_key`, `store_key` | intero | Giornata e negozio |
| `season`, `season_year`, `phase` | testo | `PE` o `AI`, annata, fase |
| `revenue_to_date`, `cost_to_date` | decimale | Vendite della stagione e loro costo |
| `on_hand`, `stock_cost`, `expected_revenue` | numero | Residuo, al costo e ai prezzi proposti |
| `season_margin_pct`, `margin_headroom`, `below_threshold` | numero, logico | Margine di stagione, euro sopra la soglia, sotto soglia |
| `reduced_discounts`, `clearance_loss` | numero | Sconti ridotti e perdita delle liquidazioni |
| `outlet_basis`, `outlet_pieces`, `outlet_cost`, `outlet_revenue`, `outlet_profit`, `margin_with_outlet_pct` | testo, numero | Residuo per l'outlet: proiezione o reale, pezzi, costo, ricavo, utile o perdita, margine con l'outlet |

## 4. Come si verifica

- **Colonne e definizioni.** Le viste sono in `V4__powerbi_views.sql` (calendario e obiettivi), `V6__omnichannel_views.sql` (negozi, articoli, canali, vendite, transazioni, ingressi, funnel), `V14__assortment_snapshot.sql` (previsioni, giacenze, resi, assortimento, saldi) e `R__vista_giacenze.sql`. Il controllo si fa con `SHOW CREATE VIEW v_fact_sales;` nel database.
- **Relazioni in Power BI.** Si vedono nella vista Modello del file `.pbix`; l'immagine `powerbi/modello_stella.png` è un'istantanea.
- **Le tabelle sotto le viste.** I diagrammi sono in [Diagramma ER](diagramma-er.md).

## 5. Limiti dichiarati

- La pagina descrive le viste, non il contenuto del `.pbix`: relazioni, misure e colonne calcolate del modello Power BI possono differire da quanto scritto qui finché non si rilegge il file.
- Le descrizioni di `payment_method` e `source` sono volutamente generiche: i valori ammessi dipendono dal codice dell'applicazione, non dalla vista.
- I dati sono sintetici e la rete di negozi è inventata: i valori non dicono nulla su un'azienda reale.
