# KPI

Quali indicatori calcola l'applicazione, con quale formula, da quali tabelle e con quali regole sul periodo. La pagina riguarda i numeri; la struttura del database è in [architettura-e-dati.md](architettura-e-dati.md), le previsioni in [previsioni.md](previsioni.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### Due famiglie di indicatori

| Famiglia | Fonte | Endpoint (`GET /api/v1/kpi/...`) |
| --- | --- | --- |
| **Righe di vendita**: fatturato, margine, pezzi, classifiche | tabella `sale` | `summary`, `monthly`, `stores`, `districts`, `categories`, `top-products` |
| **Omnicanale**: visitatori, conversione, scontrino medio, funnel online, andamento orario | tabelle `sales_transaction`, `store_traffic`, vista `v_fact_web_funnel` | `channel`, `funnel`, `hourly` |

Tutti gli endpoint accettano `from` e `to` (formato `AAAA-MM-GG`). `channel` e `hourly` accettano anche il filtro `channel` (`STORE` oppure `ONLINE`). La lettura richiede un utente MANAGER o ADMIN, oppure una chiave tecnica con permesso di lettura (vedi [sicurezza.md](sicurezza.md)).

### Il periodo

Senza `from` e `to` i KPI usano **gli ultimi 12 mesi che terminano con l'ultima vendita registrata**, non con la data di oggi. Se è dato solo `to`, l'inizio è 12 mesi prima; se è dato solo `from`, la fine è l'ultima vendita. Così le dashboard non restano vuote quando i dati non arrivano fino a oggi.

### Indicatori sulle righe di vendita

| Indicatore | Formula | Note |
| --- | --- | --- |
| Fatturato | somma di `amount` | importo di riga già al netto dello sconto |
| Margine | somma di `amount - cost_amount` | il costo di riga è scritto nella riga di vendita quando la vendita viene registrata (per i file dei negozi lo ricava l'import dall'anagrafica tramite l'EAN) |
| Margine % | margine ÷ fatturato × 100 | un decimale; zero se il fatturato è zero |
| Pezzi | somma di `quantity` | |
| Valore medio riga | fatturato ÷ numero di righe | **non** è lo scontrino medio: una riga è un articolo di uno scontrino |
| Andamento mensile | fatturato, margine e pezzi per mese, con l'obiettivo del mese | l'obiettivo è la somma degli obiettivi (`monthly_target`) di tutti i negozi |
| Realizzazione dell'obiettivo (per negozio) | fatturato ÷ obiettivo × 100 | un decimale |
| Resa al metro quadro | fatturato ÷ superficie del negozio | zero per il negozio online, che ha superficie 0 |
| Classifiche | per negozio, distretto, categoria, prodotto | prodotti ordinati per fatturato, `limit` predefinito 10 |

### Indicatori omnicanale

Per ogni canale (`STORE`, `ONLINE`) e per il totale:

```
Fatturato        = Visitatori × Conversione × Scontrino medio
Scontrino medio  = UPT × Prezzo medio unitario
```

| Indicatore | Formula | Visitatori |
| --- | --- | --- |
| Conversione % | scontrini ÷ visitatori × 100 | negozio: ingressi contati (`store_traffic`); online: sessioni del funnel |
| Scontrino medio | fatturato ÷ scontrini | |
| UPT (pezzi per scontrino) | pezzi ÷ scontrini | |
| Prezzo medio unitario | fatturato ÷ pezzi | |
| Quota sul fatturato | fatturato del canale ÷ fatturato di tutti i canali | calcolata su tutti i canali anche con il filtro |

Sono conteggiati solo gli scontrini con stato `COMPLETED`, per data di competenza (`business_date`). I rapporti con denominatore zero valgono zero.

**Funnel del negozio online**, in sei passi: sessioni, prodotto visto, aggiunta al carrello, checkout avviato, pagamento avviato, ordine. Per ogni passo: percentuale rispetto al passo precedente e rispetto alle sessioni. In più: conversione complessiva (ordini ÷ sessioni), abbandono del carrello (100 − ordini ÷ aggiunte al carrello) e abbandono dopo l'avvio del pagamento (100 − ordini ÷ pagamenti avviati).

**Andamento orario**: sempre 24 righe, dalle 0 alle 23, anche per le ore senza vendite; scontrini, fatturato, visitatori e conversione del negozio per ora.

### Dove si vedono

Dashboard Thymeleaf (`/`), SPA React (`/app/`), Power BI (connettore Web sugli stessi endpoint e viste `v_fact_*`), sintesi del giorno (`/api/v1/kpi/daily-snapshot` e commento dell'assistente), blocco serale (`/api/v1/kpi/evening-block`, vedi [assistente](assistente.md)). Tutte usano le stesse query.

## 2. Decisioni e motivi

| Decisione | Motivo |
| --- | --- |
| **Periodo predefinito ancorato all'ultima vendita** | Con dati che finiscono ieri o a un mese fa, "ultimi 12 mesi da oggi" darebbe una pagina vuota o parziale; ancorarsi all'ultima vendita dà sempre 12 mesi pieni |
| **Importi in `BigDecimal` con arrotondamento esplicito** (`HALF_UP`, 1 o 2 decimali) | Nessun errore di virgola mobile sui soldi; il numero mostrato è sempre quello calcolato, non un arrotondamento dell'interfaccia |
| **Divisione per zero = 0, non errore** | Un periodo senza vendite o un negozio senza ingressi deve produrre una pagina leggibile, non un errore |
| **Scomposizione moltiplicativa del fatturato** (visitatori × conversione × scontrino medio) | Dice *perché* il fatturato cambia: più traffico, più acquisti, o carrelli più ricchi |
| **Righe e scontrini tenuti distinti** | Il valore medio riga (da `sale`) e lo scontrino medio (da `sales_transaction`) misurano cose diverse e nel nome dell'indicatore non si confondono |
| **Solo scontrini `COMPLETED`** | Carrelli in attesa, rifiutati o scaduti non sono vendite (vedi [negozio-online-e-pagamenti.md](negozio-online-e-pagamenti.md)) |
| **Totali per giorno o per prodotto prima, anagrafiche dopo** | Le query leggono prima il solo indice `ix_sale_kpi` e solo dopo uniscono negozi, prodotti, categorie e calendario. Una versione con la join diretta su 1,6 milioni di righe superava i 3 minuti |
| **SQL esplicito, una sola implementazione** | Dashboard, API e Power BI non possono dare numeri diversi per lo stesso periodo |

## 3. Come si verifica

| Che cosa | Come |
| --- | --- |
| Formule omnicanale (rapporti, divisioni per zero) | Test `ChannelKpiTest`, `OmnichannelKpiServiceTest` |
| Chi può leggere i KPI | Test `SecurityIT` (ruoli e chiavi tecniche sugli endpoint) |
| Coerenza fra canali e totale | Nel risultato di `GET /api/v1/kpi/channel` la riga `ALL` è la somma delle righe `STORE` e `ONLINE` per fatturato, scontrini e pezzi |
| Coerenza fra endpoint | Il fatturato di `summary` per un periodo coincide con la somma di `monthly` per lo stesso periodo |
| Controllo a mano su un periodo | In SQL: `SELECT SUM(amount), SUM(amount - cost_amount) FROM sale WHERE sale_date BETWEEN ? AND ?` deve dare fatturato e margine di `summary` |
| Tempi | Le query dei KPI devono usare `ix_sale_kpi`: `EXPLAIN` mostra `Using index` |
| Numeri nel commento dell'assistente | Il controllo dei numeri (`NumberGuard`) verifica che ogni cifra del testo esista nei fatti del giorno; vedi la pagina sull'assistente |

## 4. Limiti dichiarati

- **Obiettivi per mese intero.** L'obiettivo di un negozio somma i mesi che iniziano dal primo giorno del mese di `from` fino a `to`: con un periodo che taglia un mese a metà, il fatturato è parziale ma l'obiettivo è di mese pieno, e la realizzazione risulta più bassa del reale.
- **Mesi senza vendite non compaiono** nell'andamento mensile, anche se hanno un obiettivo.
- **Conversione del totale.** La riga `ALL` divide gli scontrini di tutti i canali per la somma di ingressi in negozio e sessioni online: è un indicatore di insieme, non confrontabile con la conversione di un singolo canale.
- **Ingressi simulati.** Gli ingressi dei negozi e il funnel online sono generati dal simulatore e non da contapersone reali; la conversione del negozio ha quindi il valore che il modello di simulazione le dà.
- **Costo fissato alla registrazione.** Il margine usa il costo scritto nella riga al momento dell'inserimento o dell'import: una variazione successiva del costo di listino non ricalcola le vendite già registrate.
- **Nessun confronto automatico con l'anno precedente** né KPI a parità di negozi: l'applicazione mostra periodi, non variazioni.
- **Valute e imposte.** Importi in euro come vengono forniti; non è modellata l'IVA e il canale TheLook (schema separato) ha importi in dollari letti come euro.
