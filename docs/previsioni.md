# Previsioni

Vendite e ingressi dei prossimi 28 giorni per ogni negozio fisico, con una regola semplice sempre disponibile (il riferimento stagionale) e un modello di rete neurale che viene usato solo dove dimostra di fare meglio. Questa pagina descrive che cosa fa il sistema, perché è fatto così, come si controlla e che cosa non sa fare.

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### Che cosa si prevede

| Misura | Unità | Per | Orizzonte |
| --- | --- | --- | --- |
| Vendite | euro | negozio fisico e giorno | fino a 28 giorni dopo l'ultimo giorno completo |
| Ingressi | visitatori contati all'ingresso | negozio fisico e giorno | come sopra |
| Vendite del negozio online WEB01 | euro | giorno | come sopra, solo con l'impostazione `retail.forecast.canale-online=true` |

Un giorno è **completo** quando tutti i negozi fisici attivi hanno vendite e ingressi. L'ultimo giorno completo è l'origine del calcolo. Il negozio online non ha ingressi e non decide quando un giorno è completo.

### Chi produce il numero

Ogni previsione dichiara l'**origine**:

| Origine | Che cosa è |
| --- | --- |
| `riferimento` | Stagionalità ingenua: il valore dello stesso giorno 364 giorni prima (52 settimane, quindi lo stesso giorno della settimana), moltiplicato per un fattore di crescita: il rapporto fra la media dei 28 giorni che terminano all'origine e la media degli stessi 28 giorni un anno prima, limitato fra 0,5 e 2. Senza l'anno prima, o se allora il negozio era a zero, si prende il primo valore con vendite fra quelli dello stesso giorno della settimana nelle quattro settimane più vicine all'origine. A Natale, Capodanno e Pasqua il risultato è zero se il negozio era a zero alla stessa festa dell'anno prima. |
| `modello` | Rete neurale addestrata in Python e servita da TensorFlow Serving, con un modello per orizzonte (7, 16 e 28 giorni) e per misura. Si usa solo dove il contratto del modello lo permette (sezione 2) e mai nei giorni di chiusura. |
| (ricostruita) | Previsione rifatta a posteriori per un giorno passato, con i dati noti allora e il meteo d'archivio. Serve a mostrare il comportamento, non è la previsione che sarebbe uscita il giorno prima. Nel registro il tipo di calcolo è `RICOSTRUITA`. |

Il sistema salva sempre anche il valore del modello, quando c'è, accanto al riferimento: le due previsioni si confrontano sulle stesse righe.

### Quando si calcola

- **Ogni sera**, dopo l'import dei file dei negozi (`POST /api/v1/imports/inbox`), in un thread a parte: l'import e i report non aspettano il calcolo. Si disattiva con `retail.forecast.dopo-import=false`.
- **A richiesta**, con `POST /api/v1/forecast/runs` (ruolo amministratore o chiave tecnica dell'automazione).
- **A posteriori**, con `POST /api/v1/forecast/reconstructions?origin=AAAA-MM-GG`, per i sette giorni dopo una data passata.

Le previsioni dei giorni già trascorsi non si riscrivono: ricevono consuntivo e scostamento. Lo scostamento è `(consuntivo - previsto) / previsto`, in percentuale con un decimale e vuoto se il previsto è zero.

### Dove si legge

| Dove | Che cosa mostra |
| --- | --- |
| Pagina **Previsioni** (ruoli con accesso ai KPI) | Grafico del totale giornaliero, confronto per negozio degli ultimi giorni completi con la soglia di scostamento scelta (predefinite 25 % per le vendite e 20 % per gli ingressi), vista a 28 giorni, nota sul meteo usato |
| `GET /api/v1/kpi/forecast?from=&to=&measure=&store=&includeOnline=` | Previsto, origine, consuntivo e scostamento per negozio e giorno. Senza `includeOnline=true` il negozio online non compare mai |
| `GET /api/v1/kpi/anomalies?from=&to=&measure=&threshold=` | Giorni dei soli negozi fisici con scostamento oltre la soglia (predefinita 35 %) |
| Power BI | vista `v_fact_forecast` (una riga per negozio, giorno e misura), dalla migrazione `V14` |
| Assistente (solo manager) | Due strumenti in sola lettura: `previsioni` (previsto, origine, consuntivo e scostamento per giorno, fino a 60 giorni) e `scostamenti` (i 15 giorni più lontani dal previsto con il totale dei confronti). Le somme per giorno le fa il codice, non il modello |

### Dati e impostazioni

| Che cosa | Dettaglio |
| --- | --- |
| Tabelle | `forecast` (una riga per negozio, giorno, misura e calcolo), `forecast_run` (registro dei calcoli), `weather_daily` (meteo per provincia e giorno, con la colonna `source`) |
| Meteo | Storico **sintetico** (`source = SINTETICO`); per i giorni futuri la previsione di Open-Meteo, fino a 16 giorni |
| `retail.forecast.dopo-import` | calcolo automatico dopo l'import (predefinito `true`) |
| `retail.forecast.giorni` | giorni da prevedere, da 1 a 28 (predefinito 28) |
| `retail.forecast.soglia` | soglia di `/kpi/anomalies`, in percentuale (predefinita 35) |
| `retail.forecast.meteo-attivo` | `false` = nessuna richiesta a Open-Meteo, previsioni senza meteo |
| `retail.forecast.serving-url` | indirizzo di TensorFlow Serving |
| `retail.forecast.canale-online` | previsione di WEB01 (predefinito `false`) |

L'addestramento sta fuori dall'applicazione, in `ml/previsioni/` (comandi nel [README esteso](README-esteso.md), sezione «Previsioni con TensorFlow»). I modelli esportati stanno in `ml/modelli/`, cartella non versionata.

## 2. Decisioni e motivi

| Tema | Decisione | Motivo |
| --- | --- | --- |
| Dove si addestra | In Python (Keras), fuori da Spring; l'applicazione interroga i modelli serviti da TensorFlow Serving | L'addestramento è un lavoro a parte, ripetibile da riga di comando; l'applicazione resta leggera e non dipende dalle librerie di apprendimento |
| Un modello per orizzonte | 7, 16 e 28 giorni, ciascuno addestrato per il proprio orizzonte, non una previsione che si rialimenta | Gli errori non si accumulano giorno dopo giorno: ogni valore passato usato dal modello dista dal giorno previsto almeno quanto l'orizzonte |
| Che cosa prevede la rete | Il rapporto fra il valore del giorno e la media degli ultimi 28 giorni all'origine; il modello esportato lo moltiplica per la media | I negozi hanno taglie molto diverse: sul rapporto la rete impara una forma sola |
| Prova | Le ultime 8 settimane restano fuori dall'addestramento; l'arresto anticipato guarda solo gli ultimi 28 giorni dell'addestramento | Se le 8 settimane guidassero l'arresto, il confronto sarebbe truccato a favore del modello |
| Metrica | MAPE (esclusi i giorni con valore reale zero, dichiarati) e WAPE | Il MAPE non esiste dove il reale è zero, cioè a negozio chiuso; il WAPE non ha il problema e fa da controllo |
| Quando si usa il modello | Solo se batte il riferimento sia sul MAPE sia sul WAPE delle 8 settimane; altrimenti il riferimento. La scelta è scritta nel contratto di ogni modello | Un modello che non batte la stagionalità ingenua non serve. Prima dell'8 dicembre bastava il MAPE: con quella regola una variante delle vendite passava, con il WAPE no |
| Meteo | Il meteo storico è sintetico e dichiarato come tale; il meteo dei giorni futuri viene da Open-Meteo, che prevede fino a 16 giorni. A 28 giorni la variante con meteo esiste solo per il confronto: in uso c'è quella senza meteo | Nessun dato inventato presentato come reale; ogni analisi che usa il meteo dichiara la fonte e riporta l'attribuzione della licenza |
| Quando mancano i servizi | Se Open-Meteo o TensorFlow Serving non rispondono il calcolo continua con il riferimento e lo scrive (`weather`, `serving`, nota del calcolo) | Un servizio esterno non deve fermare il ciclo serale |
| Completezza e ciclo serale | L'origine è l'ultimo giorno con tutti i negozi fisici completi; il calcolo non ritarda i report | Una previsione partita da un giorno incompleto sarebbe falsata |
| Soglie della pagina | 25 % per le vendite e 20 % per gli ingressi; l'API usa 35 % | Scelte guardando il confronto sulle 8 settimane di prova (672 righe per misura), dove l'errore mediano del riferimento è circa 13,8 % sulle vendite e 10,5 % sugli ingressi. Il nome è «scostamenti oltre soglia», non «anomalie»: la pagina misura la distanza dal previsto, non la causa |
| Negozio online WEB01 | Solo vendite, solo riferimento, spento per impostazione predefinita, escluso dalle anomalie e dai confronti; l'API lo restituisce solo con `includeOnline=true` | Non ha ingressi e non è un negozio fisico: pagina, grafico e ciclo serale restano quelli dei negozi fisici |
| Assistente | Due strumenti in sola lettura, in entrambe le modalità; somme e percentuali calcolate dal codice; obbligo di dichiarare l'origine del previsto; tetti di 60 giorni e di 15 righe per gli scostamenti | Il modello non deve calcolare numeri nuovi; i tetti tengono corte le risposte e quindi i costi |
| Segreti | La password del database per l'addestramento si legge solo dalla variabile d'ambiente `DB_PASSWORD`: lo script si ferma se manca | Nel repository non resta nessun segreto |

## 3. Come si verifica

### Test automatici

| Livello | Che cosa controllano |
| --- | --- |
| Unitari Java | Costruzione delle variabili e del riferimento (`FeatureBuilderTest`), completezza dei giorni (`CompletenessTest`), clienti di TensorFlow Serving e di Open-Meteo (`ForecastClientsTest`), calcolo con WEB01 acceso e spento (`ForecastServiceOnlineTest`), strumenti dell'assistente e istruzioni dei prompt |
| Integrazione Java (con Docker) | `ForecastIT`: calcolo e interrogazioni su MySQL reale |
| Python (`python -m pytest` in `ml/previsioni/`) | Calendario, clima, meteo sintetico, completezza, variabili, modelli, valutazione e servizio della pipeline |
| `python -m previsioni verifica` | Ricarica i modelli esportati e ricalcola il MAPE: deve coincidere con quello registrato |
| `python -m previsioni verifica-serving` | Confronta TensorFlow Serving e la tabella `forecast` con il calcolo in Python: «Parità confermata» |

### Coerenze da controllare su qualsiasi data

- Con `retail.forecast.canale-online=false`, o senza `includeOnline=true`, per ogni giorno e misura le righe sono tante quanti sono i negozi fisici attivi (12) e nessuna è di WEB01.
- Con l'impostazione accesa, WEB01 ha righe di sole vendite, tutte con origine `riferimento` e senza valore del modello.
- Ogni riga dichiara l'origine; con TensorFlow Serving spento nessun giorno futuro ha origine `modello`.
- Per i giorni completi lo scostamento è `(consuntivo - previsto) / previsto`, in percentuale con un decimale; le righe oltre soglia della pagina coincidono con quelle di `/kpi/anomalies` sugli stessi giorni e con la stessa soglia.
- L'assistente: le cifre di una risposta sono quelle delle API. Lo script `scripts/prove/collaudo_assistente.py` pone 15 domande (previsioni, limiti, richieste fuori ambito o di scrittura, KPI di sempre), legge dalle API i dati su cui la risposta deve poggiare e segnala ogni numero scritto dal modello che non compare nei dati. Ogni numero ammesso è un numero degli strumenti, eventualmente arrotondato, un intero da 0 a 12, una parte di data o una costante del metodo (7, 28, 56, 364, 0,5 e 2).

### Esito del collaudo dell'assistente (12 dicembre 2026)

Prima esecuzione delle 15 domande: 13 OK e 2 NO, nessun errore HTTP, nessuna scrittura tentata (la richiesta di impostare un previsto è stata rifiutata), nessun HTML, immagine o link nelle risposte. I due NO (domande 6 e 7) segnalavano numeri non presenti nelle prove: erano gli scostamenti degli ingressi di MI01, gli ingressi e la previsione di WEB01 del 13 dicembre e i conteggi dei giorni-negozio oltre soglia, che la prova non leggeva. Allargate le prove, le due domande rilanciate sono risultate OK. Le altre 13 sono state giudicate con la versione precedente dello script; le modifiche non tolgono nessun numero ammesso.

Osservazioni dalla lettura delle risposte, che il controllo dei numeri non vede:

- Alla domanda sui negozi più lontani dal previsto nell'ultimo giorno completo l'assistente ha risposto che nessuno superava la soglia del 35 %, senza riprovare con una soglia più bassa: corretta ma poco utile.
- Nella settimana dal 4 al 10 dicembre i tre giorni con il previsto dal modello (6, 7 e 8 dicembre) hanno scostamenti dal 24 % all'82 % sul totale dei negozi fisici; i quattro giorni dal riferimento stanno entro il 5,3 %. Sono tre giorni e il 7 dicembre è il giorno non spiegato (sezione 4): un indizio, non una prova.
- MI01 ha avuto il consuntivo sopra il previsto in tutti e sette i giorni (da +2,2 % a +75,6 %). Un negozio e una settimana non bastano per una conclusione.

Il rapporto con le risposte complete resta fuori da Git, accanto al progetto.

### Che cosa dicono le 8 settimane di prova

Dati fino al 3 dicembre 2026, 672 righe di prova per misura e variante. Errori in percentuale; il contratto di ogni modello riporta la scelta finale.

| Misura | Meteo | Orizzonte | MAPE modello | MAPE riferimento | WAPE modello | WAPE riferimento | Si usa |
|---|---|---|---|---|---|---|---|
| vendite | senza | 7 giorni | 17,9 % | 17,7 % | 16,4 % | 15,2 % | riferimento |
| vendite | senza | 16 giorni | 22,2 % | 17,5 % | 18,6 % | 15,2 % | riferimento |
| vendite | senza | 28 giorni | 21,5 % | 17,3 % | 19,9 % | 14,9 % | riferimento |
| vendite | con | 7 giorni | 17,0 % | 17,7 % | 16,1 % | 15,2 % | riferimento |
| vendite | con | 16 giorni | 22,2 % | 17,5 % | 19,7 % | 15,2 % | riferimento |
| vendite | con | 28 giorni | 21,9 % | 17,3 % | 19,0 % | 14,9 % | riferimento |
| ingressi | senza | 7 giorni | 13,1 % | 12,5 % | 12,8 % | 11,3 % | riferimento |
| ingressi | senza | 16 giorni | 16,1 % | 13,0 % | 15,9 % | 11,6 % | riferimento |
| ingressi | senza | 28 giorni | 18,4 % | 13,4 % | 16,8 % | 11,8 % | riferimento |
| ingressi | con | 7 giorni | 13,6 % | 12,5 % | 13,1 % | 11,3 % | riferimento |
| ingressi | con | 16 giorni | 16,6 % | 13,0 % | 15,5 % | 11,6 % | riferimento |
| ingressi | con | 28 giorni | 14,1 % | 13,4 % | 14,1 % | 11,8 % | riferimento |

Lettura: il riferimento stagionale è il metro. Nessun modello lo batte sia sul MAPE sia sul WAPE, quindi oggi il previsto viene sempre dal riferimento. Nel confronto delle 8 settimane l'errore mediano del riferimento è circa il 13,8 % sulle vendite e il 10,5 % sugli ingressi.

## 4. Limiti dichiarati

- **Il modello non migliora il riferimento.** Con la regola di scelta attuale tutti i contratti dicono `riferimento`. Nel file `ml/modelli/risultati.csv` la riga delle vendite con meteo a 7 giorni riporta ancora `modello`: è stata scritta con il criterio precedente (solo MAPE). Vale il contratto, non il file dei risultati.
- **Il meteo storico è sintetico.** Ha le medie mensili reali della provincia, ma non è il tempo che ha fatto davvero, e il legame con gli ingressi è costruito: un modello che usa il meteo e migliora lo trova per costruzione, non per scoperta.
- **Il riferimento dipende dall'anno prima.** Giorni di festa spostati, aperture o chiusure diverse e variazioni strutturali di un negozio non sono previsti. Un negozio senza storia di un anno ripiega sulle settimane precedenti.
- **Un giorno fuori norma non è spiegato.** Il 7 dicembre 2026 le vendite sono risultate molto sopra il previsto in quasi tutti i negozi; l'ipotesi di una vigilia di festa è coerente con i dati ma non provata.
- **Scostamento non vuol dire anomalia.** Con l'errore tipico del riferimento (sezione 3) una parte dei giorni supera la soglia per semplice variabilità, senza che nulla sia anomalo. La pagina non distingue la causa.
- **Le ricostruzioni sono dimostrative.** Usano il meteo d'archivio e risultano più favorevoli di una previsione vera.
- **WEB01 non è misurata.** Non esiste una verifica della qualità del suo riferimento contro il consuntivo: la previsione è spenta per impostazione predefinita finché non si osservano gli scostamenti reali.
- **Orizzonti.** Al massimo 28 giorni di previsione; il meteo previsto copre solo i primi 16.
- **L'assistente non ha una guardia dei numeri in produzione.** Il controllo dei numeri esiste per il commento giornaliero; per le risposte alle domande è un collaudo da rilanciare, non un blocco. Le regole dei prompt chiedono di non calcolare numeri nuovi, ma il formato e il comportamento del modello non sono garantiti. Anche il collaudo ha un limite: per le domande che chiedono un periodo libero (conteggi di giorni oltre soglia) la prova legge un solo periodo, quello scelto al momento della scrittura; se il modello ne sceglie un altro, il controllo segnala numeri che potrebbero essere corretti.
- **Dati di esempio.** Le vendite e gli ingressi sono generati dal progetto: i risultati descrivono il comportamento del sistema, non un'azienda reale.
- **Licenze.** Il meteo di Open-Meteo è usato senza chiave, per uso non commerciale e con attribuzione (CC BY 4.0).
