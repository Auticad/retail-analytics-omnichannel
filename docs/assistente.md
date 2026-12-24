# Assistente e commento del giorno

Come funzionano le domande in italiano sui KPI e il commento serale: che cosa fa il modello, che cosa fa il codice e che cosa succede quando il modello non c'è. I numeri a cui l'assistente si appoggia sono spiegati in [kpi.md](kpi.md); chi può chiamare le API è in [sicurezza.md](sicurezza.md); il ciclo che spedisce il commento su Telegram e per email è in [automazioni-e-report.md](automazioni-e-report.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### Due funzioni, un principio

| Funzione | Endpoint | Chi può chiamarla | Che cosa fa il modello |
|---|---|---|---|
| Domanda libera | `POST /api/v1/assistant/ask` | solo `MANAGER` | sceglie gli strumenti da chiamare e scrive la risposta |
| Commento del giorno | `GET /api/v1/assistant/daily-summary?date=` | `MANAGER` e chiave tecnica di lettura (`SYSTEM_READ`) | trasforma in 3-5 frasi fatti già calcolati |

In entrambe il principio è lo stesso: **i numeri li calcola il codice, il modello li racconta**. Il modello non legge il database e non fa somme.

### La domanda libera

1. La richiesta (`question`, al massimo 500 caratteri; `mode` facoltativo) arriva al servizio, che controlla che la chiave del fornitore scelto ci sia e consuma una richiesta del tetto giornaliero.
2. Il modello riceve le istruzioni di sistema con la data di oggi e gli strumenti della modalità scelta.
3. Il modello chiama gli strumenti che servono; ogni strumento è un metodo Java che usa gli stessi servizi delle API KPI (nessuna scrittura).
4. Il modello scrive la risposta in markdown. La risposta contiene anche l'elenco degli strumenti usati (`toolsUsed`), la durata e la modalità.

Due modalità:

| Modalità | Scopo | Strumenti | Lunghezza |
|---|---|---|---|
| `KPI` (predefinita) | risponde solo su vendite, negozi, prodotti, canali e orari della catena | 12: i 10 dei KPI (calendario, riepilogo, negozi, distretti, categorie, prodotti, andamento mensile, canali, funnel, orario) più previsioni e scostamenti | al massimo 8 righe |
| `ESTESO` | consulente di retail analytics: spiega anche metodi e strategie, distinguendo i dati che il sistema ha da quelli che mancano | 18: i 12 sopra più taglie, giacenze, resi, proposte di assortimento e i due strumenti del canale di riferimento TheLook | al massimo 25 righe, con sezioni |

Le istruzioni sono nel codice (`AssistantService`) e un test (`AssistantIstruzioniTest`) controlla che la modalità `KPI` porti la data di oggi, che la `ESTESO` lasci i numeri agli strumenti e che entrambe restino in sola lettura e nell'ambito dei dati della catena.

### Il commento del giorno

```mermaid
flowchart LR
    F["Fatti del giorno<br/>5 query, senza modello"] --> C{"Già in cache<br/>con fatti identici?"}
    C -- sì --> R["Risposta in cache"]
    C -- no --> M["Il modello scrive<br/>3-5 frasi"]
    M --> G{"Controllo dei numeri<br/>NumberGuard"}
    G -- ok --> A["Commento AI"]
    G -- numero estraneo,<br/>testo vuoto o troppo lungo,<br/>modello assente --> T["Testo fisso<br/>con nota del motivo"]
```

- Il giorno richiesto deve essere concluso (al più ieri) e non più vecchio di 30 giorni (`retail.assistant.summary-max-age-days`).
- Un giorno senza vendite non chiama il modello: risponde con una frase fissa e non viene messo in cache, perché i file dei negozi possono ancora arrivare.
- Se per quel giorno c'è già un commento con fatti identici, lo restituisce: un secondo tentativo di n8n non paga una seconda chiamata. Se i fatti cambiano (un file importato dopo), il commento viene riscritto.
- Il testo del modello deve essere non vuoto, di al massimo 900 caratteri, e **ogni numero che contiene deve comparire nei fatti del giorno**. Sono ammessi: numeri arrotondati o senza segno, interi da 0 a 12 ("i 12 negozi") e le parti delle date dei fatti. I nomi di negozi e prodotti si tolgono prima del controllo.
- Con qualunque problema si usa il **testo fisso**: stesse informazioni, frasi scritte dal codice, numeri presi dai fatti. Il campo `source` della risposta dice se il commento è `AI` o `TESTO_FISSO`, e `note` spiega il motivo.

### Le immagini di sintesi

`GET /api/v1/kpi/daily-snapshot` disegna un PNG 1280x720 con schede, fatturato e obiettivo per mese e fatturato per distretto. Non chiama il modello: usa solo i servizi KPI, quindi è gratuito e ripetibile con gli stessi numeri delle API. Lo leggono gli stessi ruoli dei KPI.

### Il blocco serale

Dopo la sintesi, il messaggio della sera porta una seconda immagine con tre pannelli (previsioni, magazzino e resi, assortimento e saldi) e un testo fisso.

- `GET /api/v1/kpi/evening-block` disegna il PNG 1280x720.
- `GET /api/v1/kpi/evening-block/text` restituisce `{ "date", "text" }`, entro i 1024 caratteri della didascalia di Telegram.

Non chiama il modello. Legge le tabelle salvate (ultimo calcolo delle previsioni, ultima giacenza, ultima fotografia di assortimento e margini), senza ricalcolare: i numeri sono quelli che Power BI importa. Due differenze volute rispetto alle pagine: le previsioni coprono solo i sette giorni successivi al giorno richiesto e i resi solo gli ultimi 28 giorni. Un pannello senza dati scrive che il dato manca; nel flusso n8n, se il blocco non risponde, la sintesi parte comunque.

### Fornitore del modello (OpenAI o Anthropic)

Il modello è uno solo alla volta, scelto con `retail.ai.provider` (variabile d'ambiente `RETAIL_AI_PROVIDER`): `openai` (predefinito) oppure `anthropic`. L'applicazione contiene entrambi gli starter di Spring AI, ma `spring.ai.model.chat=${retail.ai.provider}` ne lascia attivo uno solo: senza questa scelta i due modelli renderebbero ambiguo il `ChatClient.Builder` e l'avvio fallirebbe. Un valore diverso dai due spegne entrambi e l'applicazione non parte: è voluto, meglio un errore chiaro che un assistente muto.

| | OpenAI (predefinito) | Anthropic |
|---|---|---|
| Chiave (solo variabile d'ambiente) | `OPENAI_API_KEY` | `RETAIL_ANTHROPIC_API_KEY` |
| Modello | `spring.ai.openai.chat.model` (`gpt-6-luna`) | `spring.ai.anthropic.chat.model` (`claude-sonnet-5-5`) |
| Tetto ai token generati | `max-completion-tokens=6000` | `max-tokens=6000` |
| Formato della chiave controllato | inizia con `sk-` ma non con `sk-ant-` | inizia con `sk-ant-` |

Per passare ad Anthropic si impostano le due variabili dell'utente Windows, si apre un PowerShell nuovo e si riavvia l'applicazione. La variabile `ANTHROPIC_API_KEY` non va usata: Claude Code la legge e smette di usare l'abbonamento. `ChiaveModello` accetta solo la chiave del fornitore scelto, non la scrive nei log e registra all'avvio fornitore e modello. `temperature`, `top-p` e `top-k` non si impostano: con Anthropic sono ignorati. Strumenti, istruzioni e controllo dei numeri sono gli stessi per entrambi i fornitori; cambia solo chi risponde, quindi dopo ogni cambio si ripete il collaudo.

### Chat di prova con fonti esterne (modalità WEB, fasi 15 e 15-bis)

Terza modalità dello stesso assistente (non una chat nuova): oltre agli strumenti KPI e previsioni ha tre strumenti esterni: `meteo`, `inizioSaldi` e, dalla fase 15-bis, `indiceVenditeIstat`. Serve a provare, con limiti stretti e dichiarati, che cosa succede quando una risposta dipende da una fonte fuori dall'applicazione.

| Aspetto | Come è fatto |
|---|---|
| Interruttore | `retail.assistant.fonti-esterne.attive`, **spento** nel repository e in `application-prod.properties`. Si accende solo in locale, in `config/local-secrets.properties` (fuori da Git). Spento, la domanda in modalità WEB risponde 503 prima di chiamare il modello o un sito: non spende nulla e lascia una riga `BLOCCATO_FLAG` nel registro |
| Fonti ammesse | Un elenco chiuso nel codice (`ClientFontiEsterne`): `api.open-meteo.com`, `geocoding-api.open-meteo.com` e, dalla fase 15-bis, `esploradati.istat.it`; solo https, senza porta né credenziali, senza redirect, risposta letta al massimo per 200.000 byte. L'elenco non si cambia da configurazione, perché la configurazione non deve poter aprire un sito nuovo |
| Meteo | `meteo(citta, giorni)`: qualunque località (anche non legata ai negozi), da 1 a 7 giorni da oggi. Il nome è controllato con un'espressione regolare (solo lettere, spazi, punto, apostrofo, trattino; massimo 60 caratteri), poi codificato nell'indirizzo. Cache di 30 minuti in memoria. Licenza dei dati: Open-Meteo.com, CC BY 4.0, riportata in fondo alla risposta |
| Saldi | `inizioSaldi(anno)`: regola fissa, primo sabato di gennaio e primo sabato di luglio, con la nota «data indicativa, non ufficiale: controlla i siti ufficiali». Nessun sito consultato (decisione del 21/12) |
| Andamento del mercato (fase 15-bis) | `indiceVenditeIstat(settore)`: indice Istat del valore delle vendite del commercio al dettaglio (flusso `120_337_DF_DCSC_COMMDET_1_14`, Italia, base 2021 = 100, dati grezzi) per abbigliamento, calzature, non alimentare e totale. Restituisce gli ultimi 3 mesi pubblicati, ciascuno con la variazione sullo stesso mese dell'anno prima calcolata dal codice. Una sola richiesta scarica 15 mesi di tutti i settori (circa 40 KB) e resta in memoria 12 ore. Il settore è scelto da un elenco chiuso: il modello non compone mai l'indirizzo. La risposta XML si legge con DTD ed entità esterne disattivate. Licenza dei dati: Istat, CC BY 4.0, riportata in fondo alla risposta. Struttura e forma della richiesta verificate il 21/12/2026 su tre risposte reali |
| Altre tendenze di mercato | Nessuna fonte attiva: colore o capo più cercato, mode e prezzi dei concorrenti ricevono la risposta fissa «dato non disponibile in questa chat di prova» |
| Limiti | Al massimo 2 strumenti esterni per domanda (`max-strumenti-per-domanda`) e 20 richieste esterne al giorno (`max-chiamate-al-giorno`). Il contatore è **in memoria**, come quello del modello (`AiBudget`): riparte a mezzanotte (fuso di Roma) o al riavvio. Una richiesta di rete conta anche se fallisce; una risposta dalla cache no |
| Fonti in fondo alla risposta | Le scrive il codice, non il modello: nome del dominio come testo da copiare nel browser, mai un indirizzo cliccabile; la pagina mostra i link come testo semplice |
| Registro d'uso | Tabella `assistant_usage_log` (V13): data, ruolo, modalità, domini, strumenti, numero di richieste esterne, esito, stato dell'interruttore. Il nome utente c'è solo se la persona spunta la casella di consenso nella pagina Assistente. Non c'è mai il testo di domande o risposte |
| Contenuti esterni | Non si scrivono sul PC: nessun codice della fase 15 apre file; un test lo controlla sul bytecode. Ciò che torna da un sito è trattato come dato, non come istruzione (regola 7 delle istruzioni) |

Modello. Il predefinito di OpenAI è `gpt-6-luna` (circa un decimo del prezzo di `gpt-6.1-terra`, secondo il listino letto il 21/12/2026); con le chiamate a strumenti funziona solo con `reasoning-effort=none`, già impostato. Per il collaudo, finché dura il credito Anthropic (scadenza 8/01/2027), si usa Claude Sonnet 5.5: `RETAIL_AI_PROVIDER=anthropic` e la chiave `RETAIL_ANTHROPIC_API_KEY` nelle variabili dell'utente Windows (procedura in `guide/fase-15-procedura-chiave-anthropic.html`).

Attivazione: aggiungere `retail.assistant.fonti-esterne.attive=true` in `config/local-secrets.properties`, riavviare l'applicazione, scegliere «Fonti esterne (prova)» nella pagina Assistente. Disattivazione: togliere la riga (o metterla a `false`) e riavviare; il 30/12 si disattivano tutti e tre i livelli (flag, chiavi dei modelli, ricarica del credito OpenAI).

### Senza chiave

L'applicazione parte lo stesso. Il log dice `Assistente KPI non attivo`, le domande rispondono 503 con il messaggio che spiega la variabile da impostare (`OPENAI_API_KEY` o `RETAIL_ANTHROPIC_API_KEY`, secondo il fornitore), il commento del giorno usa il testo fisso. La chiave non si scrive in nessun file del progetto e non finisce nei log: il codice conserva solo un booleano.

## 2. Decisioni e motivi

- **Il modello non calcola.** È la regola numero 1 delle istruzioni: ogni numero deve venire da uno strumento chiamato per quella domanda; niente stime, somme, differenze o percentuali nuove. Un modello può sbagliare un'addizione in modo plausibile; uno strumento Java no.
- **Sola lettura.** Gli strumenti non scrivono e le istruzioni dichiarano che l'assistente non può modificare dati o inviare messaggi. L'accesso alla domanda libera è limitato al ruolo `MANAGER`.
- **Il commento è verificato, la domanda no.** Il commento ha un compito stretto (riscrivere fatti noti), quindi si può controllare ogni cifra. Una domanda libera ha risposte di forma imprevedibile: lì la difesa è nei vincoli sulle istruzioni e nell'elenco degli strumenti usati, che permette di risalire all'origine dei numeri.
- **Un tetto giornaliero in aggiunta al limite di spesa.** `retail.assistant.max-calls-per-day` (predefinito 100) conta domande e commenti insieme. Il conteggio vive in memoria e riparte a mezzanotte (fuso di Roma) o al riavvio: è una seconda difesa dopo il limite mensile impostato nella console di OpenAI, contro un workflow in loop o un ciclo di prove.
- **Un tempo massimo per ogni chiamata.** `retail.assistant.timeout` (predefinito 90 s) interrompe la chiamata e risponde 503 invece di tenere appesa la richiesta. Le chiamate usano thread virtuali, così non occupano i thread del server web.
- **Il testo fisso c'è sempre.** Il messaggio serale deve partire anche quando il modello è spento, lento o scrive un numero sbagliato: è meglio un testo ripetitivo ma corretto di nessun testo.
- **"Ieri" si conta sul fuso di Roma**, come nel ciclo serale; l'orologio è un componente sostituibile, così i test usano una data fissa.
- **Nel log non c'è la domanda.** Si registra la lunghezza, la modalità, gli strumenti e i millisecondi, per non conservare ciò che scrive l'utente.
- **La chat con fonti esterne è un'altra modalità, spenta di base.** Un interruttore spento deve costare zero: la verifica avviene prima del modello e del sito, e il tentativo si registra comunque, così si vede chi ci prova. Gli host sono nel codice, non in configurazione; le fonti nella risposta sono testo, non link; il tetto di 20 richieste al giorno è in memoria come quello del modello, perché è un'app didattica e non servono garanzie dopo un riavvio (decisione del 21/12: il criterio «il limite vale anche dopo un riavvio» è stato abbandonato).
- **Il canale TheLook è tenuto separato.** Le istruzioni dell'assistente vietano di sommarlo o confrontarlo con il negozio online WEB01: è un insieme di dati di riferimento diverso.

## 3. Come si verifica

| Che cosa | Come | Esito atteso |
|---|---|---|
| Controllo dei numeri | `.\mvnw.cmd test -Dtest=NumberGuardTest` | 8 metodi di test verdi |
| Commento: cache, testo fisso, tetto, giorni non validi | `.\mvnw.cmd test -Dtest=DailySummaryServiceTest` | 9 metodi di test verdi |
| Endpoint e codici di risposta | `.\mvnw.cmd test -Dtest=AssistantApiControllerTest` | 9 metodi di test verdi |
| Istruzioni di sistema | `.\mvnw.cmd test -Dtest=AssistantIstruzioniTest` | 4 metodi di test verdi |
| Fonti esterne (fasi 15 e 15-bis) | `.\mvnw.cmd test -Dtest=SaldiRegolaTest,ContatoreFontiEsterneTest,ClientFontiEsterneTest,MeteoEsternoTest,IstatCommercioTest,FontiEsterneToolsTest,FontiEsterneFlagTest` | 42 metodi di test verdi, senza rete (trasporto simulato); per l'Istat anche una risposta reale salvata il 21/12/2026 in `src/test/resources/istat/` |
| Immagine di sintesi | `.\mvnw.cmd test -Dtest=DailySnapshotServiceTest,SnapshotRendererTest,KpiSnapshotControllerTest` | verdi |
| Strumenti | `.\mvnw.cmd test -Dtest=KpiToolsTest,PrevisioniToolsTest,AssortimentoToolsTest,CanaleOnlineToolsTest` | verdi |
| Senza chiave | avviare senza `OPENAI_API_KEY` (o, con Anthropic, senza `RETAIL_ANTHROPIC_API_KEY`) e chiamare `POST /api/v1/assistant/ask` | 503 con il messaggio sulla variabile |
| Controllo della chiave per fornitore | `.\mvnw.cmd test -Dtest=ChiaveModelloTest` | 9 metodi di test verdi |
| Avvio con Anthropic senza chiave | `.\mvnw.cmd test -Dtest=AssistenteAnthropicIT` (serve Docker per MySQL) | 1 metodo verde: l'applicazione parte, domande 503, commento a testo fisso |
| Con chiave, 15 domande | `python scripts/prove/collaudo_assistente.py` (chiede la password del manager) | nessun esito `NO`; il rapporto va in `esecuzione/collaudo`, fuori da Git |
| Solo accesso e prove, senza spesa | `python scripts/prove/collaudo_assistente.py --senza-modello` | nessuna chiamata a pagamento |

Il collaudo con il modello fa 15 chiamate a pagamento. Per ogni domanda legge dalle API KPI i dati veri, pone la domanda e controlla strumenti usati, formato, parole attese e che ogni numero della risposta compaia nei dati (stessa regola di `NumberGuard`). Gli esiti sono `OK`, `DA VEDERE` (controllo debole) e `NO` (controllo duro); il codice di uscita è 0 se nessun `NO`, 1 se almeno uno, 2 se non può iniziare.

I test della fase 15 sono stati eseguiti il 21/12/2026 in un ambiente senza Docker: unitari e controller verdi (`mvnw test`), nessun test di integrazione (V13 e l'avvio completo non sono stati provati con MySQL). La parte che chiama davvero Open-Meteo non è stata provata: la rete dell'ambiente di scrittura non raggiungeva il sito, quindi la prova dal vivo spetta a chi accende l'interruttore.

Il numero dei metodi di test è quello contato nei file al momento della scrittura (un metodo parametrico conta una volta); i test non sono stati rieseguiti da chi ha scritto questa pagina. Fanno eccezione i test della fase 15, eseguiti il 16/12/2026 con esito verde: `mvnw test` (285 test), `ChiaveModelloTest` (9) e `AssistenteAnthropicIT` (1). Quest'ultimo prova l'avvio con Anthropic, non una chiamata reale al modello.

## 4. Limiti dichiarati

- **Le risposte libere non passano da `NumberGuard`.** Il controllo automatico dei numeri vale per il commento del giorno; per le domande c'è il collaudo da lanciare a mano, non un blocco a ogni risposta. Una risposta può quindi contenere un numero non verificabile finché non si confronta con `toolsUsed`.
- **Un modello esterno, a pagamento.** Le domande e i fatti del commento vanno al fornitore del modello; le richieste contengono dati aggregati (totali, classifiche, gruppi), cioè i fatti del giorno e i risultati degli strumenti. Il modello configurato è un parametro (`spring.ai.openai.chat.model`) e il fornitore può ritirare un modello: è già successo con uno precedente, come ricorda il commento in `application.properties`.
- **Il tetto giornaliero è in memoria.** Un riavvio lo azzera; con più istanze dell'applicazione ogni istanza ha il suo conteggio. Lo stesso vale per il tetto di 20 richieste esterne della modalità WEB.
- **Modalità WEB: copertura minima.** Due fonti esterne (meteo e indice Istat), saldi con regola fissa e non ufficiale, nessun'altra tendenza di mercato. L'indice Istat è nazionale, è un numero indice e non un importo, esce con circa due mesi di ritardo (al 21/12/2026 l'ultimo mese era ottobre) e gli ultimi mesi sono provvisori: dice come va il settore in Italia, non come va la catena. Il limite di richieste del servizio Istat non è stato verificato: la cache di 12 ore tiene l'applicazione a una o due richieste al giorno. La data dei saldi può differire da quella decisa da una Regione. Il comportamento di `gpt-6-luna` con le chiamate a strumenti va confermato con le 20 domande del collaudo del 27-29/12. Il registro d'uso dice quali fonti e strumenti sono stati usati, non se la risposta era corretta.
- **La cache del commento è in memoria**, per giorno: un riavvio la svuota e un secondo commento può essere pagato.
- **Il controllo dei numeri è sulle cifre, non sul senso.** Il modello può accostare numeri veri in una frase fuorviante; le istruzioni gli chiedono di non inventare cause, ma non c'è un controllo automatico su questo.
- **Dati simulati.** Giacenze e resi usati dalla modalità `ESTESO` sono generati dalle vendite (vedi [assortimento-e-saldi.md](assortimento-e-saldi.md)); le risposte che li citano descrivono la simulazione, non un magazzino reale.
- **Quota giornaliera e qualità dipendono dal fornitore.** Tempi di risposta e disponibilità non sono sotto il controllo dell'applicazione: per questo esistono il timeout e il testo fisso.
