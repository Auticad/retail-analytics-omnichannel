# Messa in rete e configurazione

Come l'applicazione si configura (profili, segreti, variabili) e che cosa il repository prevede per farla girare su un server: contenitori, controllo di salute, memoria, porte. La pagina separa ciò che **c'è già** nel repository da ciò che **manca ancora** per esporre l'applicazione su Internet. Le protezioni dell'applicazione sono in [sicurezza.md](sicurezza.md); i dati generati all'avvio in [architettura-e-dati.md](architettura-e-dati.md); il ciclo serale, che oggi gira sul PC, in [automazioni-e-report.md](automazioni-e-report.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### I profili

| Profilo | Quando | Comportamento |
|---|---|---|
| `dev` | predefinito (`spring.profiles.default=dev`) | accende il generatore dei dati di esempio; i segreti predefiniti del repository sono ammessi con un avviso nel log |
| `test` | test automatici | come `dev` per i segreti |
| qualunque altro (per esempio `prod`) | server | l'applicazione **non parte** se il segreto dei pagamenti con carta, quello del terminale POS o la password del database hanno ancora il valore predefinito |

Il controllo è in `DefaultSecretsCheck`: «dev,prod» non basta per essere indulgenti, perché conta solo se *tutti* i profili attivi sono di sviluppo.

### Da dove arrivano le impostazioni

| Fonte | Che cosa contiene | Nel repository? |
|---|---|---|
| `application.properties` | valori predefiniti e nomi delle variabili | sì |
| Variabili d'ambiente | `DB_*`, `PAYMENT_SECRET`, `POS_SECRET`, `OPENAI_API_KEY`, `RETAIL_SECURITY_*` | no |
| `config/local-secrets.properties` | utenti, chiavi tecniche, segreti: letto in più, se esiste | **no** (escluso da Git; il modello è `config/local-secrets.example.properties`) |
| `.env` (solo con Docker Compose) | le stesse variabili, per i contenitori | **no** (il modello è `.env.example`) |

Con Docker Compose le variabili già presenti nell'ambiente prevalgono su quelle di `.env`, e il file si legge solo alla creazione del contenitore: dopo averlo cambiato serve un nuovo `docker compose up -d`.

### I contenitori

| Servizio | Come si avvia | Porta e accesso | Note |
|---|---|---|---|
| `db` (MySQL 9) | `docker compose up -d db` | `127.0.0.1:3311` | cache InnoDB da 1 GB, regolabile con `MYSQL_BUFFER_POOL`; dati nel volume `retail_mysql` |
| `app` (applicazione) | `docker compose --profile app up -d --build` | **`8081` su tutte le interfacce** | immagine con un solo JAR: API, pagine Thymeleaf su `/` e React su `/app/` |
| `payment-sim` | `docker compose up -d --build payment-sim` | `127.0.0.1:8090` | simulatore del pagamento con carta |
| `pos-terminal` | `docker compose up -d --build pos-terminal` | `127.0.0.1:8091` | terminale POS |
| `tf-serving` | `docker compose up -d tf-serving` (profilo `previsioni`) | `127.0.0.1:8501` | previsioni; richiede i modelli addestrati in `ml/modelli`, che non sono versionati |

Tutti i servizi tranne l'applicazione sono raggiungibili solo dal computer su cui girano. Il riavvio dei contenitori è manuale per impostazione predefinita (`RESTART_POLICY=no`); sul server si imposta `unless-stopped` nel `.env`.

### Cosa serve per partire

Sono obbligatori nel `.env` (Compose si ferma con un errore se mancano): `MYSQL_ROOT_PASSWORD`, `DB_PASSWORD`, `PAYMENT_SECRET`, `POS_SECRET`. Per entrare nelle pagine riservate servono le password di `admin`, `manager` e `cassa` (`RETAIL_SECURITY_USERS_*`, almeno 16 caratteri); le chiavi tecniche per Power BI e n8n sono facoltative (almeno 32 caratteri). Altre variabili utili sul server: `SPRING_PROFILES_ACTIVE=prod`, `RESTART_POLICY`, `APP_MEM_LIMIT`, `MYSQL_BUFFER_POOL`, `RETAIL_GENERATOR_ENABLED`, e gli indirizzi pubblici del pagamento (`PAYMENT_SIMULATOR_URL`, `PAYMENT_RETURN_URL`, `PAYMENT_NOTIFY_URL`, `POS_NOTIFY_URL`).

### L'immagine dell'applicazione

- Si costruisce in due stadi: Maven e JDK 21 compilano anche l'app React; poi un'immagine solo JRE esegue il JAR.
- Non gira come root: utente di sistema con identificativo fisso e senza shell di accesso.
- Ha un controllo di salute (`/actuator/health`, ogni 30 secondi, 90 secondi di tolleranza all'avvio). L'indirizzo è l'unico dell'actuator accessibile senza accesso; il resto dell'actuator è riservato agli amministratori e comunque ne sono esposti solo `health` e `info`.
- La memoria della JVM è il 70% del limite del contenitore (`mem_limit`, 1 GB predefinito, `APP_MEM_LIMIT`).

### Il percorso di una messa in rete

```mermaid
flowchart LR
    U["Browser"] -->|HTTPS| P["Reverse proxy<br/>(non ancora nel repository)"]
    P --> A["app :8081"]
    A --> D[("MySQL")]
    A --> S["payment-sim :8090"]
    A --> T["pos-terminal :8091"]
```

Che cosa c'è già e che cosa manca:

| Elemento | Stato |
|---|---|
| Immagine non root, controllo di salute, segreti obbligatori, rifiuto dei segreti predefiniti, riavvio configurabile | **presente** |
| Variabili per gli indirizzi pubblici del pagamento | **presenti** |
| HTTPS con un reverse proxy davanti all'applicazione | **non ancora nel repository** |
| Porta 8081 limitata al solo reverse proxy | **da fare**: nel compose è pubblicata su tutte le interfacce |
| Utente senza privilegi, accesso SSH solo con chiave e firewall sul server | **da fare**, fuori dal repository: sono operazioni sul server |
| Copie di sicurezza del database | **non previste** |

## 2. Decisioni e motivi

- **Meglio non partire.** Con un profilo diverso da `dev` e `test`, un segreto predefinito ferma l'applicazione all'avvio: accettare pagamenti firmati con un segreto che chiunque legga il codice conosce è peggio che non avviarsi.
- **Nessun segreto ha un valore in `compose.yaml`.** Le variabili obbligatorie hanno la forma `${VARIABILE:?messaggio}`: se mancano Compose si ferma e dice quale impostare. Il file `.env` non entra mai nel repository.
- **Segreti separati per carta e POS.** Il terminale POS ha un segreto proprio, distinto da quello del simulatore di carta, così un segreto compromesso non permette di firmare anche le notifiche dell'altro canale.
- **Solo l'applicazione è pubblicata fuori dal computer.** Database, simulatori e TensorFlow Serving sono legati a `127.0.0.1`: il commento del compose ricorda la revisione di sicurezza del 30/11 per il database (solo dal PC, non dalla rete locale), e lo stesso vale per i simulatori e TensorFlow Serving. L'applicazione resta su `8081` perché è l'unica che deve essere raggiungibile.
- **Il riavvio automatico è una scelta del server.** In locale il riavvio è manuale (lo dichiarano i commenti del compose); sul server si imposta `RESTART_POLICY=unless-stopped`, così i contenitori ripartono dopo un riavvio della macchina.
- **Un solo JAR per interfaccia e API.** Meno servizi da pubblicare: un solo indirizzo e un solo certificato davanti.
- **Il limite di memoria è dichiarato, non lasciato al caso.** Senza `mem_limit` la percentuale della JVM si applicherebbe a tutta la memoria di Docker; il limite predefinito è dichiarato provvisorio nel `Dockerfile` e nel compose, da confermare con `docker stats`.
- **I dati di esempio non sono i dati veri.** Il generatore, acceso nel profilo `dev`, sostituisce i dati delle migrazioni con 2.500 articoli, circa 12.000 varianti e lo storico di scontrini, ingressi e funnel; con dati già presenti non rigenera, salvo `retail.generator.force=true` (che svuota le tabelle di vendita).

## 3. Come si verifica

| Che cosa | Come | Esito atteso |
|---|---|---|
| Il compose è valido e i segreti sono richiesti | `docker compose config --quiet` senza `.env` | errore che nomina una variabile mancante |
| Il compose è valido con il `.env` | `docker compose config --quiet` con `.env` completo | nessun output, codice di uscita 0 |
| Attenzione | non lanciare `docker compose config` senza `--quiet` e non incollarne l'output | stampa i valori risolti, segreti compresi |
| I segreti predefiniti sono rifiutati | `.\mvnw.cmd test -Dtest=DefaultSecretsCheckTest` | verde |
| Avvio con il profilo di produzione | avviare con `SPRING_PROFILES_ACTIVE=prod` e un segreto predefinito | l'applicazione si ferma con un messaggio che nomina le impostazioni |
| Salute | `curl http://localhost:8081/actuator/health` | `UP` |
| Stato del controllo di salute del contenitore | `docker ps` | `(healthy)` accanto all'applicazione dopo il periodo di avvio |
| Porte esposte | `docker compose ps` | solo `8081` senza `127.0.0.1` |
| Memoria | `docker stats --no-stream` con l'applicazione in uso | applicazione e database sotto i limiti impostati |
| Nessun segreto nel repository | `git ls-files \| Select-String -Pattern '(^\|/)\.env$','local-secrets\.properties$'` | nessuna corrispondenza |

Questa pagina è stata scritta leggendo `compose.yaml`, `Dockerfile`, `.env.example`, `application.properties` e `DefaultSecretsCheck`; chi l'ha scritta non ha avviato Docker, quindi i comandi della tabella non sono stati eseguiti qui.

## 4. Limiti dichiarati

- **Senza reverse proxy l'applicazione parla solo HTTP.** Password, cookie di sessione e chiavi tecniche viaggerebbero in chiaro: non va esposta su Internet così.
- **La porta 8081 è aperta su tutte le interfacce** nel compose: sul server va chiusa al solo reverse proxy (o legata a `127.0.0.1`) e tutto il resto bloccato dal firewall.
- **Esempio per un server pubblico.** La cartella `deploy/` contiene un compose di produzione e un Caddyfile con segnaposto: con Caddy l'applicazione è raggiungibile solo in HTTPS, con certificati Let's Encrypt e la porta 8081 legata a `127.0.0.1`. Non fanno parte del compose di base e non sono stati provati su altri server oltre a quello dimostrativo del 17/12/2026.
- **Il generatore è acceso per impostazione predefinita nei contenitori** (`RETAIL_GENERATOR_ENABLED` vale `true` se non specificato, anche con `prod`): al primo avvio produce lo storico di esempio, con un costo di tempo e di memoria da mettere in conto su un server piccolo.
- **Le chiavi dei modelli non sono passate dal compose.** Nei contenitori l'assistente resta spento (domande 503, commento a testo fisso) finché la chiave del fornitore scelto (`OPENAI_API_KEY` o `RETAIL_ANTHROPIC_API_KEY`) non viene aggiunta; è una scelta compatibile con un server pubblico senza chiavi a pagamento, non una dimenticanza.
- **Il ciclo serale non si sposta con l'applicazione.** n8n, Power BI e il simulatore di file girano sul PC; l'applicazione sul server non li sostituisce.
- **Una sola istanza e nessuna copia di sicurezza.** Il database sta in un volume Docker; se il server viene cancellato, i dati vanno rigenerati dal generatore o reimportati.
- **Le misure di memoria sono dell'autore, sul proprio PC.** Vanno ripetute sul server con il carico reale: sono un punto di partenza per `APP_MEM_LIMIT` e `MYSQL_BUFFER_POOL`, non una garanzia.
- **TensorFlow Serving e le previsioni addestrate non sono nel repository**: chi clona deve addestrare i modelli o lasciare spento il profilo `previsioni`.
