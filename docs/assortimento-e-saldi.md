# Assortimento, saldi e outlet

Le proposte di riordino e di sconto che l'applicazione calcola per ogni negozio: quali varianti riordinare, quali articoli scontare, come scalano gli sconti durante i saldi e che cosa finisce all'outlet. È un motore di **proposte in sola lettura**: non ordina niente e non cambia nessun prezzo. Le giacenze e i resi su cui lavora sono simulati (vedi i limiti). I KPI di vendita sono in [kpi.md](kpi.md); l'assistente che cita le proposte è in [assistente.md](assistente.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### Da dove vengono i dati

| Dato | Origine | Note |
|---|---|---|
| Vendite | tabella `sale` | le stesse dei KPI |
| Prezzo di listino, costo, stagione | tabella `product` (`list_price`, `unit_cost`, `season`) | la stagione è `PE`, `AI` oppure continuativa; un valore mancante o sconosciuto vale continuativo |
| Giacenze | tabella `stock_snapshot`, una rilevazione ogni lunedì, ultime 13 settimane | **simulate**: la classe `DatiAssortimento` le calcola dalle vendite all'avvio e ogni mattina alle 5:30 (fuso di Roma) |
| Resi | tabella `sales_return` | simulati allo stesso modo |
| Fotografia per Power BI | tabelle `assortment_proposal` e `season_balance` | copia giornaliera del risultato del motore (vedi sotto) |

### Il calendario delle stagioni

Ogni stagione stagionale ha un'annata e quattro fasi; il continuativo non ha fasi ed è sempre «in stagione».

```mermaid
flowchart LR
    A["In stagione<br/>prezzo pieno"] --> B["Pre-saldi<br/>promozioni vietate"] --> C["Saldi<br/>programma di sconti"] --> D["Outlet<br/>residuo"]
```

| Stagione | Inizia | Saldi | Outlet fino a |
|---|---|---|---|
| `AI` (autunno-inverno) | 1 luglio | dal primo sabato di gennaio a fine febbraio | 30 giugno, poi parte l'annata successiva |
| `PE` (primavera-estate) | 1 gennaio | dal primo sabato di luglio al 31 agosto | 31 dicembre |

Il pre-saldi dura 30 giorni prima dell'inizio dei saldi (parametro `giorni-divieto-promozioni`; in Italia il divieto cambia da regione a regione, 0, 15, 30 o 40 giorni: qui è quello lombardo). L'inizio dei saldi è il primo sabato del mese: è una semplificazione di simulazione, perché in realtà lo fissano le Regioni.

### Il riassortimento

Vale in stagione piena e in pre-saldi, fino al giorno prima dei saldi; in saldi e outlet non si riordina. Per una variante (taglia e colore) in un negozio:

1. Ha venduto nelle 8 settimane precedenti e la giacenza copre meno delle settimane di consegna (3 per impostazione predefinita).
2. Se l'articolo, in quel negozio, è **lento**, il riordino è sospeso.
3. Si ordina fino a coprire la consegna più la copertura obiettivo (4 settimane): `vendite delle 8 settimane ÷ 8 × (consegna + copertura) − giacenza`, arrotondato per eccesso.
4. Nelle stagioni stagionali la copertura si accorcia ai giorni di prezzo pieno che restano dopo l'arrivo; se dopo l'arrivo resta meno di una settimana non si riordina (`TROPPO_TARDI`).

La priorità è alta se la giacenza è zero, media altrimenti.

### Lo sconto

Un articolo è **lento** se in quel negozio vende meno di 1 pezzo a settimana (sulle 8 settimane), ha almeno un pezzo in giacenza e la giacenza copre più di 12 settimane. Il continuativo non si sconta mai.

- **In stagione piena:** sconto standard del 20%. Se il margine sul costo scende sotto il 15%, si propone il massimo sconto, a scalini di 5 punti, che lo rispetta; se nessuno sconto di almeno 5 punti lo rispetta, non si propone nulla (`SENZA_MARGINE`).
- **In pre-saldi:** si prepara lo sconto che partirà il primo giorno dei saldi (le promozioni sono ancora vietate).
- **In saldi:** vale il programma qui sotto.
- **In outlet:** nessuna proposta di sconto; il residuo è analizzato a parte.

### Il programma saldi

Si scontano solo gli articoli lenti della stagione. Per la settimana *n* dei saldi (1 nei primi sette giorni):

| Caso | Sconto |
|---|---|
| Articolo lento | 30% + 5 punti per ogni settimana trascorsa |
| Articolo fermo (nessuna vendita da 2 settimane) | 30% + 10 punti per settimana trascorsa |
| «Più fermi», fino al 15% dello stock della stagione nel negozio | parte da 50% e resta lì |
| Tetto prima dell'ultima settimana | 50% |
| Ultima settimana, articoli fermi nella fascia di listino concordata | 70% (liquidazione, anche sotto costo) |

Vincoli sul margine: nel primo mese di saldi il margine sul costo del singolo articolo resta almeno al 10% (lo sconto scala a scalini di 5 punti). Dopo il primo mese non c'è un pavimento sul singolo articolo (parametro opzionale: se valorizzato, vale ancora); vale invece il **margine medio della stagione nel negozio**, che non deve scendere sotto una soglia (0 per impostazione predefinita, cioè mai in perdita). Se lo farebbe, si riducono gli sconti proposti a scalini di 5 punti, cominciando dall'articolo con il margine unitario più basso. Le liquidazioni dell'ultima settimana non vengono ridotte dal vincolo: pesano sul margine di stagione e il bilancio le riporta a parte.

Il margine di stagione è `(fatturato realizzato + ricavo atteso sul residuo − costo realizzato − costo del residuo) ÷ (costo realizzato + costo del residuo)`: il realizzato viene dalle vendite della stagione fino all'ultima rilevazione, il residuo è la giacenza della rilevazione.

### L'outlet e il confronto con la liquidazione

Finiti i saldi, il residuo va all'outlet a uno sconto medio del 50% sul listino. Per ogni stagione e negozio l'analisi riporta pezzi, quota dello stock, capitale al costo, ricavo atteso, utile o perdita rispetto al costo ed effetto sul margine di stagione. In più c'è il confronto, articolo per articolo, fra **liquidare nell'ultima settimana dei saldi (70%)** e **lasciare l'articolo all'outlet (50%)**: i numeri sono riportati, la scelta è dell'utente.

### Dove si vede

| Accesso | Dettaglio |
|---|---|
| API | `GET /api/v1/assortimento/proposte` con `data`, `negozio`, `categoria`, `azione` (`RIASSORTIMENTO` o `SCONTO`), `limite` (25 per elenco, massimo 100); ruoli come i KPI (`MANAGER`, `ADMIN`, lettura di sistema) |
| Interfaccia | pagina Assortimento del frontend React |
| Assistente | modalità `ESTESO`: strumenti taglie, giacenze, resi e proposte di assortimento |
| Power BI | viste `v_fact_assortment`, `v_fact_season_balance`, `v_fact_stock`, `v_fact_return` (fase 16) |

La risposta contiene calendario, parametri usati, riepilogo, elenchi di riassortimenti e sconti, bilanci di stagione, analisi dell'outlet, confronti di liquidazione e le definizioni. Per una data futura si usano i dati dell'ultima rilevazione.

### La fotografia giornaliera (fase 16)

Power BI importa tabelle e non può chiedere un calcolo. Dopo aver aggiornato giacenze e resi (all'avvio e alle 5:30) l'applicazione chiede al motore le proposte del giorno **senza il limite di righe** e le salva in `assortment_proposal`, con i bilanci di stagione e l'analisi dell'outlet in `season_balance`. Ripetere lo stesso giorno sostituisce le righe; si conservano le ultime 90 giornate (`retail.assortimento.fotografia.giorni`). Le cifre sono quelle delle API: il motore non è duplicato. Se il salvataggio fallisce resta la fotografia precedente e il log riporta l'errore. I confronti di liquidazione articolo per articolo non sono salvati: si leggono dalle API e dalla pagina Saldi.

### I parametri

Sono ipotesi di lavoro, non dati dei fornitori, e si cambiano in `application.properties` con il prefisso `retail.assortimento.` (le righe commentate nel file riportano i nomi).

| Parametro | Predefinito |
|---|---|
| tempo di consegna | 3 settimane |
| copertura obiettivo dopo l'arrivo | 4 settimane |
| soglia di articolo lento | meno di 1 pezzo a settimana e copertura oltre 12 settimane |
| margine minimo sul costo e sconto standard in stagione | 15% e 20% |
| giorni di divieto prima dei saldi | 30 |
| saldi: sconto iniziale, più fermi, quota stock più fermi | 30%, 50%, 15% |
| saldi: scalino lento e fermo, tetto, ultima settimana | 5, 10, 50%, 70% |
| saldi: margine minimo nel primo mese, durata del primo mese | 10%, 30 giorni |
| margine minimo di stagione per negozio, sconto outlet | 0%, 50% |
| generazione di giacenze e resi: attiva, rilevazioni conservate, orario | sì, 13, ogni giorno alle 5:30 |
| giornate di proposte e bilanci conservate per Power BI | 90 |

I valori sono controllati all'avvio (per esempio lo sconto iniziale non può superare il tetto, il tetto non può superare lo sconto dell'ultima settimana, nessuno sconto sopra il 90%): fuori dai limiti il motore rifiuta i parametri.

## 2. Decisioni e motivi

- **Le regole sono funzioni pure, senza database.** `RegoleAssortimento`, `RegoleSaldi`, `RegoleOutlet`, `MargineStagione` e `CalendarioStagioni` fanno solo aritmetica e date; il servizio legge giacenze e vendite e le chiama. I commenti del codice lo dichiarano: così si provano con pochi numeri.
- **Proposte, non azioni.** Il motore non scrive nulla, non ordina e non cambia prezzi, e il commento del servizio lo dichiara. La fotografia della fase 16 è una copia in sola lettura per i report. Le decisioni (per esempio liquidazione contro outlet) restano all'utente.
- **Il margine è sul costo, qui.** Nelle regole di assortimento il margine è `(prezzo − costo) ÷ costo`; nei KPI il margine percentuale è `margine ÷ fatturato` ([kpi.md](kpi.md)). Sono due definizioni diverse e non vanno confrontate.
- **Il prezzo scontato si arrotonda per eccesso**, così il margine mostrato non scende mai sotto il minimo per un centesimo.
- **Il vincolo di margine della stagione sostituisce il pavimento per articolo.** Il commento del codice spiega che la versione precedente metteva il costo come pavimento su ogni articolo; la fase successiva lo ha sostituito con il margine medio di stagione per negozio, tenendo il pavimento come parametro opzionale.
- **La liquidazione dell'ultima settimana è fuori dal vincolo.** È una scelta consapevole, da valutare contro l'outlet: per questo il bilancio la riporta a parte.
- **Il calendario è un punto solo.** L'inizio dei saldi è calcolato in un'unica funzione e il divieto di promozioni è un parametro: cambiarli non richiede di toccare le regole.
- **Tutto ciò che è «casuale» è deterministico.** Per giacenze e resi, ogni scelta è un CRC32 di negozio, variante, riga o settimana: due esecuzioni sugli stessi dati danno le stesse righe, quindi i risultati sono confrontabili e i test ripetibili.
- **I casi esclusi si contano.** Ogni riga ha un esito (`PROPOSTA`, `FUORI_FASE`, `TROPPO_TARDI`, `SOSPESO_ARTICOLO_LENTO`, `NON_NECESSARIO`, `SENZA_MARGINE`, `NON_APPLICABILE`), così il riepilogo dice anche perché una riga non è diventata una proposta.

## 3. Come si verifica

| Che cosa | Come | Esito atteso |
|---|---|---|
| Calendario | `.\mvnw.cmd test -Dtest=CalendarioStagioniTest` | 7 metodi di test verdi |
| Riassortimento e sconto standard | `.\mvnw.cmd test -Dtest=RegoleAssortimentoTest` | 17 metodi di test verdi |
| Programma saldi | `.\mvnw.cmd test -Dtest=RegoleSaldiTest` | 19 metodi di test verdi |
| Margine di stagione e outlet | `.\mvnw.cmd test -Dtest=MargineStagioneTest,RegoleOutletTest` | 9 e 7 metodi di test verdi |
| Servizio e strumenti dell'assistente | `.\mvnw.cmd test -Dtest=AssortimentoServiceTest,AssortimentoToolsTest` | verdi |
| Proposte su MySQL reale | `.\mvnw.cmd test -Dtest=ProposteAssortimentoIT,DatiAssortimentoIT` | verdi (richiedono Docker) |
| Fotografia e viste per Power BI | `.\mvnw.cmd verify` (classe `FotografiaAssortimentoIT`) | 6 metodi di test verdi (richiedono Docker) |
| Un calcolo a mano | prendere dall'API una proposta di riassortimento e rifare `vendite8 ÷ 8 × (consegna + copertura) − giacenza` con i parametri della risposta | la quantità coincide, per eccesso |
| Il margine di un prezzo scontato | `(prezzo scontato − costo) ÷ costo` su una proposta di sconto | non sotto il minimo del periodo, salvo la liquidazione |
| Una data dentro i saldi | `GET /api/v1/assortimento/proposte?data=AAAA-MM-GG` con una data nei saldi | sconti scalati secondo la settimana; riepilogo con outlet e liquidazioni |

Il numero dei metodi di test è quello contato nei file al momento della scrittura (un metodo parametrico conta una volta); i test non sono stati rieseguiti da chi ha scritto questa pagina.

## 4. Limiti dichiarati

- **Giacenze e resi sono simulati.** Derivano dalle vendite con regole deterministiche (copertura di 5-9 settimane in negozio, 6-10 online; rotture sulle taglie centrali; resi circa 1% in negozio e 2% online). Le proposte descrivono la simulazione, non un magazzino reale. I KPI e il commento serale non leggono queste tabelle; le pagine di Power BI della fase 16 sì, e vanno presentate come dati simulati.
- **I parametri sono ipotesi.** Tempi di consegna, coperture e soglie non vengono dai fornitori della catena.
- **Il residuo di una stagione in corso è una proiezione**: giacenza meno le vendite delle 8 settimane portate al ritmo di allora. Non tiene conto dell'effetto degli sconti sulle vendite (le accelerano: il residuo vero è minore) né dei riordini. Il ricavo dell'outlet suppone che tutto il residuo si venda allo sconto medio: è un tetto, non una previsione.
- **Nessun costo di magazzino o del capitale** nel confronto fra liquidazione e outlet.
- **L'inizio dei saldi è semplificato** (primo sabato del mese): le date reali le fissano le Regioni.
- **Una sola finestra di vendita (8 settimane)** per giudicare un articolo lento: un articolo molto stagionale può sembrare lento fuori periodo.
- **Non c'è calendario delle promozioni future né ordini ai fornitori:** il motore non li conosce, e l'assistente è istruito a dirlo.
