# Automazioni e report serali

Che cosa succede ogni sera alle 19:00: import dei file dei negozi, aggiornamento del modello Power BI, riepilogo su Telegram, commento del giorno e immagine di sintesi. La descrizione completa del ciclo e delle credenziali è nella sezione «Ciclo serale» del [README](../README.md); qui ci sono la struttura dei workflow, le decisioni e come controllarli. Il commento e le immagini sono spiegati in [assistente.md](assistente.md); l'import dei file in [architettura-e-dati.md](architettura-e-dati.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### I tre workflow n8n

I file sono in `n8n/` e si importano in n8n. Sono esportati **inattivi** e ripuliti con `scripts/prove/pulisci_export_n8n.py`: senza identificativo dell'istanza, senza ID di workflow e di credenziali, senza il riferimento al flusso degli errori e al sotto-workflow. Dopo l'importazione si ricollegano le credenziali (restano i nomi, per sapere quali creare), si sceglie il workflow «Retail Analytics - report e commento» nel nodo «Avvia report e commento», si imposta il flusso degli errori, si sostituisce la chat Telegram (`<TELEGRAM_CHAT_ID>`) e solo allora si attiva il workflow.

| File | Ruolo | Come parte |
|---|---|---|
| `ciclo-serale.json` | importa i file, aggiorna Power BI, manda il riepilogo | ogni sera alle 19:00 (espressione `0 19 * * *`) oppure «Avvio manuale» |
| `report-e-commento.json` | commento del giorno, immagine di sintesi, messaggio Telegram ed email | lo avvia il ciclo serale dopo il riepilogo, senza aspettarlo; si può lanciare anche a mano |
| `errori-ciclo-serale.json` | manda su Telegram l'errore di un workflow | inattivo come gli altri: si collega ai workflow nelle impostazioni (il testo del workflow lo indica con «Error workflow») |

### Il ciclo serale, passo per passo

```mermaid
flowchart TD
    S["19:00 - parametri"] --> H["Salute dell'applicazione<br/>/actuator/health"]
    H -- non risponde --> A1["Avviso Telegram<br/>app non raggiungibile"]
    H -- ok --> Q{"Simulatore attivo?"}
    Q -- sì --> SIM["Simulatore dei negozi<br/>POST /imports/sample-files"]
    Q -- no --> IMP
    SIM --> IMP["Import della cartella<br/>POST /imports/inbox"]
    IMP --> REG["Registro degli import<br/>GET /imports"]
    REG --> V{"Import completo?"}
    V -- no --> A2["Avviso Telegram<br/>Power BI NON aggiornato"]
    V -- sì --> TOK["Token Power BI"] --> REF["Richiesta di aggiornamento"]
    REF --> W["Attesa di 1 minuto<br/>e controllo dello stato"]
    W -- in corso --> W
    W -- completato --> K["KPI del giorno<br/>GET /kpi/summary"]
    W -- fallito --> A3["Avviso Telegram"]
    K --> R["Riepilogo della sera su Telegram"]
    R --> RC["Avvia report e commento"]
```

1. **Salute.** Se l'applicazione non risponde parte un avviso e il ciclo si ferma: alle 19:00 l'applicazione deve essere già avviata.
2. **Simulatore (facoltativo).** Con il parametro `simulatore` attivo scrive nella cartella da importare i file del giorno precedente, come se li mandassero i negozi.
3. **Import.** Importa i file presenti nella cartella, poi legge il registro degli import.
4. **Valutazione.** Bloccano l'aggiornamento di Power BI i file rifiutati per intero (`REJECTED`), gli errori imprevisti (`ERROR`) e i file mancanti del giorno rispetto a `fileAttesi` (26 nella configurazione esportata). Le righe scartate di un file importato in parte (`PARTIAL`) producono solo un avviso.
5. **Power BI.** Ottiene un token, chiede l'aggiornamento del modello e controlla lo stato ogni minuto, fino a `maxControlli` (20) controlli.
6. **Riepilogo.** Un messaggio Telegram con il fatturato del giorno e la durata dell'aggiornamento.
7. **Report e commento**, in un workflow a parte e senza attesa: chiede il commento del giorno; chiede l'immagine di sintesi; manda su Telegram la foto con il commento in didascalia e un'email con commento, immagine e link al report.

Gli stati dei file vengono dal registro degli import: l'API archivia ogni file secondo l'esito, e un file che dà un errore imprevisto resta nella cartella da importare per un nuovo tentativo, mentre gli altri proseguono.

### Cosa succede quando qualcosa manca

| Situazione | Effetto |
|---|---|
| Il commento non arriva | parte un avviso e la sintesi esce lo stesso, con «Commento non disponibile» |
| Il commento è a testo fisso | il messaggio dice il motivo; vedi [assistente.md](assistente.md) |
| L'immagine non arriva | parte il solo testo su Telegram e l'email non parte |
| L'email non parte | avviso su Telegram |
| File dei negozi mancanti o rifiutati | Power BI non viene aggiornato e il report resta quello del giorno prima, completo |

### Avvio dell'applicazione sul PC

Tre script in `scripts/windows/`: `avvia-app.ps1` attende MySQL, copia il JAR fuori da `target` e avvia l'applicazione con i log fuori dal repository; `registra-avvio.ps1` (una volta, da amministratore) la fa partire all'accesso a Windows; `ferma-app.ps1` chiude solo il processo Java sulla porta 8081. Prima di `spring-boot:run` si esegue `ferma-app.ps1`, dopo `avvia-app.ps1`.

## 2. Decisioni e motivi

- **Si aggiorna Power BI solo con dati completi.** Se un file è rifiutato o manca, il report di ieri, completo, è meglio di un report di oggi con un negozio in meno. Il motivo è scritto nel [README esteso](README-esteso.md), che spiega anche perché non c'è un aggiornamento pianificato di riserva.
- **Un workflow a parte per report e commento.** Il commento può impiegare fino a tre minuti (chiamata a un modello esterno); il ciclo non lo aspetta, così il riepilogo dei dati arriva comunque e un problema del commento non blocca niente.
- **L'email la manda n8n, non Power BI.** Lo dice il [README esteso](README-esteso.md): la sottoscrizione email di Power BI non può consegnare con la licenza usata. L'email di n8n contiene anche il commento e il link al report.
- **Una chiave tecnica per n8n.** n8n si autentica con la chiave `n8n` (lettura, commento, simulatore e import), non con una password di un utente; il ruolo è descritto in [sicurezza.md](sicurezza.md).
- **I segreti restano fuori dai workflow.** Nei JSON esportati ci sono solo i nomi delle credenziali di n8n (l'identificativo interno è vuoto) e segnaposto; le credenziali (chiave tecnica, Power BI, bot Telegram, SMTP) stanno nell'archivio di n8n.
- **L'indirizzo dell'applicazione è quello visto da Docker.** Il workflow chiama l'applicazione tramite `host.docker.internal` sulla porta 8081, perché n8n gira in un contenitore e l'applicazione sul PC.
- **Il ciclo è ripetibile.** L'import riconosce i file già caricati (hash del file univoco, vedi [diagramma-er.md](diagramma-er.md)): rilanciarlo dopo un guasto non duplica le vendite.

## 3. Come si verifica

| Che cosa | Come | Esito atteso |
|---|---|---|
| I workflow non contengono segreti | `Select-String -Path n8n\*.json -Pattern 'bearer','x-api-key','smtp'` e lettura dei blocchi `credentials` | solo nomi di credenziali di n8n con identificativo vuoto, nessun valore |
| Segnaposto presenti | `Select-String -Path n8n\*.json -Pattern 'TELEGRAM_CHAT_ID'` | almeno una corrispondenza in ogni file che manda messaggi |
| Esportazioni ripulite | `python scripts\prove\pulisci_export_n8n.py; $LASTEXITCODE` | 0; 1 = c'è da pulire (rilancia con `--scrivi`), 2 = valore sospetto, non stampato |
| Ciclo completo a mano | in n8n, «Avvio manuale» su `Retail Analytics - ciclo serale` con l'applicazione avviata | messaggio di riepilogo su Telegram; nel registro 26 file del giorno |
| Ciclo con l'applicazione spenta | spegnere l'applicazione e lanciare «Avvio manuale» | avviso «app non raggiungibile», nessun aggiornamento di Power BI |
| Commento e immagine | lanciare a mano `Retail Analytics - report e commento` | foto con didascalia su Telegram ed email |
| Parte API | `.\mvnw.cmd test -Dtest=ImportIT,DailySummaryServiceTest,KpiSnapshotControllerTest` | verdi (`ImportIT` richiede Docker per il database di prova) |
| Applicazione avviata all'ora giusta | `Get-ScheduledTask` sull'operazione registrata e `Get-NetTCPConnection -LocalPort 8081` alle 18:59 | operazione presente, porta in ascolto |

Questa pagina è stata scritta leggendo i tre file `n8n/*.json` e il codice dell'API; i workflow non sono stati eseguiti da chi l'ha scritta (l'ambiente di scrittura non raggiunge n8n, Power BI né Docker).

## 4. Limiti dichiarati

- **Il ciclo dipende da un PC acceso e dall'applicazione avviata alle 19:00.** Non è una pianificazione di un servizio sempre attivo: se il PC è spento, n8n non gira. Mettere l'applicazione su un server pubblico non sposta n8n: vedi [pubblicazione.md](pubblicazione.md).
- **Il numero di file attesi (26) è un parametro del workflow**, non un valore calcolato dall'applicazione: se cambia il numero di negozi o di tipi di file va aggiornato a mano.
- **Il simulatore dei negozi scrive file di esempio.** In un uso reale i file arrivano dai negozi e il parametro `simulatore` va spento.
- **Power BI e Telegram sono servizi esterni con credenziali proprie.** Chi clona il repository deve crearle e collegarle; senza, i nodi corrispondenti falliscono e il workflow lo segnala con gli avvisi dove sono previsti.
- **Tutti i workflow sono esportati inattivi** e il workflow degli errori non protegge finché non viene collegato. Dopo l'import vanno ricollegati a mano le credenziali, il sotto-workflow e il flusso degli errori.
- **La storia di Git contiene le esportazioni precedenti** (con l'identificativo dell'istanza e gli ID interni). Non sono segreti: la documentazione di n8n dice che gli ID non sono sensibili e che i nomi delle credenziali possono esserlo, quindi la storia non è stata riscritta. Dopo ogni nuova esportazione da n8n lo script va rilanciato.
- **Licenza Power BI Pro.** Aggiornamenti pianificati e richieste via API condividono un limite giornaliero (8, secondo il [README esteso](README-esteso.md)): più prove manuali a fine giornata possono esaurirlo.
- **Nessun nuovo tentativo automatico del ciclo.** Se qualcosa fallisce l'avviso arriva su Telegram, ma il ciclo si rilancia a mano.
