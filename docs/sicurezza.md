# Sicurezza

Come l'applicazione identifica chi la usa, che cosa gli lascia fare, dove stanno i segreti e che cosa **non** è protetto. La pagina descrive lo stato del codice; per i pagamenti firmati vedi anche [negozio-online-e-pagamenti.md](negozio-online-e-pagamenti.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### Chi può entrare

Tre tipi di accesso, tutti configurati in `config/SecurityConfig.java`:

| Tipo | Come si identifica | Credenziale |
| --- | --- | --- |
| **Persone** (`admin`, `manager`, `cassa`) | Modulo `/login`, sessione con cookie | Password; il nome utente coincide con il ruolo, in minuscolo |
| **Sistemi** (`powerbi`, `demo`, `n8n`) | Intestazione `X-API-Key`; solo per le richieste `GET` anche il parametro `api_key` (serve a Power BI, che conserva la chiave nelle credenziali e non nel file `.pbix`) | Chiave tecnica, una per sistema, revocabile togliendola dalla configurazione |
| **Pubblico** | Nessuna | Catalogo, negozio online, eventi del funnel, notifica di pagamento (protetta dalla firma), `/actuator/health` |

### Ruoli e permessi

| Ruolo | Che cosa può fare |
| --- | --- |
| `ADMIN` | Anagrafica dei negozi, import dei file, KPI, dati grezzi, Swagger, tutta l'area `/actuator`, avvio delle previsioni; non usa l'assistente |
| `MANAGER` | Dashboard e KPI, assortimento, registro degli import, dati grezzi (con i dati personali mascherati), sintesi del giorno, **assistente** (solo lui), Swagger, cassa |
| `CASSA` | Vendite e cassa del negozio fisico; non vede i KPI |
| `SYSTEM_READ` | Lettura di KPI e assortimento, sintesi del giorno, elenco dei negozi (Power BI, demo, n8n) |
| `SYSTEM_IMPORT` | Caricamento dei file dei negozi e avvio delle previsioni (solo la chiave `n8n`, che ha anche `SYSTEM_READ`) |

Le chiavi tecniche sono associate così: `powerbi` e `demo` → lettura; `n8n` → lettura e import. Le regole puntuali sono nell'elenco `requestMatchers` di `SecurityConfig` e nei gruppi di `Roles`.

### Dove stanno i segreti

| Segreto | Dove | Forma |
| --- | --- | --- |
| Password di `admin`, `manager`, `cassa` | `config/local-secrets.properties` oppure variabili `RETAIL_SECURITY_USERS_*` | Hash bcrypt (`{bcrypt}...`, costo 10) o testo in chiaro, che all'avvio viene codificato; un valore segnaposto tra `<` e `>` lascia l'utente non attivo |
| Chiavi tecniche | stesso file o `RETAIL_SECURITY_APIKEYS_*` | Almeno 32 caratteri (nel modello 64 casuali); in memoria resta solo l'impronta SHA-256 |
| `PAYMENT_SECRET`, `POS_SECRET`, `DB_PASSWORD`, `OPENAI_API_KEY`, `RETAIL_ANTHROPIC_API_KEY` | Variabili d'ambiente o file `.env` (Docker Compose) | In chiaro; `compose.yaml` rifiuta di partire se mancano i primi tre |
| Credenziali di n8n, Telegram, SMTP | Archivio delle credenziali di n8n | Cifrate da n8n |

`config/local-secrets.properties` e `.env` sono nel `.gitignore`; il repository contiene solo il modello `config/local-secrets.example.properties` e `.env.example`. Un utente senza password configurata resta spento con un avviso nel log: meglio nessun utente che una password nota.

### Altre protezioni

| Protezione | Come funziona |
| --- | --- |
| CSRF | Cookie `XSRF-TOKEN` leggibile da JavaScript e intestazione `X-XSRF-TOKEN` (modalità SPA di Spring Security). Fanno eccezione la notifica di pagamento, protetta dalla firma, e le richieste con una chiave tecnica, che non usano il browser |
| Chiave sbagliata | Una chiave presente ma errata produce subito 401: la richiesta non prosegue con la sessione del browser |
| Chiave senza sessione | La chiave vale per la richiesta corrente; nessuna sessione viene creata |
| Errori delle API | 401 e 403 in formato `problem+json`; le pagine HTML mostrano la pagina di errore standard o il login |
| Reindirizzamento dopo il login | `SafeRedirectSuccessHandler` accetta solo percorsi interni: `//sito.com` o `https://...` non portano fuori dall'applicazione (open redirect) |
| Segreti predefiniti | `DefaultSecretsCheck`: con i profili `dev` e `test` un avviso nel log; con qualunque altro profilo l'applicazione **non parte** |
| Pagamenti | Link e notifica firmati con HMAC-SHA256, confronto a tempo costante, segreti distinti per carta e POS |
| Rete (Docker Compose) | Database, simulatore di pagamento, terminale POS e TensorFlow Serving sono pubblicati solo su `127.0.0.1` |
| Dati personali | Il manager vede mascherati email, nomi, indirizzi, CAP, IP e coordinate nella pagina dei dati grezzi |

## 2. Decisioni e motivi

| Decisione | Motivo |
| --- | --- |
| **bcrypt per le password, SHA-256 per le chiavi** | Una chiave tecnica è casuale e lunga: nessuno la indovina per tentativi, quindi basta un'impronta veloce confrontabile a tempo costante. Una password scelta da una persona è prevedibile: bcrypt è lento di proposito |
| **Confronto sulle impronte, a tempo costante** | Non rivela quanti caratteri di una chiave sono giusti e non conserva le chiavi in chiaro in memoria |
| **Una chiave per sistema** | Si revoca Power BI senza fermare n8n, e un sistema ha solo i permessi che gli servono |
| **Chiavi corte o segnaposto ignorate all'avvio** | Una chiave debole darebbe una falsa sicurezza; l'avviso nel log dice quale e perché |
| **Ruoli minimi** | La cassa non vede i KPI; Power BI legge e non scrive; l'assistente a pagamento lo usa solo il manager |
| **L'avvio si ferma con i segreti predefiniti fuori da `dev` e `test`** | I valori di sviluppo sono pubblici nel repository: meglio non partire che accettare pagamenti firmati con un segreto noto |
| **Profilo `dev` come predefinito e profilo `prod` esplicito** | Chi clona parte subito con i dati di esempio; chi pubblica sul server deve scegliere il profilo e quindi impostare i segreti veri |
| **Segreti fuori dal repository** | `.gitignore` e modelli con segnaposto; i workflow di n8n sono esportati con segnaposto; guide e documentazione non contengono chiavi, percorsi personali o indirizzi |
| **Regola "STORE richiede un utente di negozio" nel controller** | Dipende da un campo del corpo della richiesta, che `SecurityConfig` non può leggere |
| **Mascheramento per ruolo, non per pagina** | Lo stesso endpoint serve ADMIN e MANAGER, ma i dati personali escono mascherati per il manager |

## 3. Come si verifica

| Che cosa | Come |
| --- | --- |
| Ruoli, CSRF, chiavi, accessi pubblici | Test `SecurityIT` (25 casi: 401 in JSON sulle API protette, login e reindirizzamenti, cassa senza KPI, manager con assistente, admin senza assistente, scrittura senza token CSRF respinta, chiave sbagliata respinta, chiave di lettura che non scrive, Power BI con intestazione o parametro) |
| Avvio con segreti predefiniti | Test `DefaultSecretsCheckTest`; a mano: avviare con `SPRING_PROFILES_ACTIVE=prod` e i segreti predefiniti, l'applicazione si ferma con un messaggio che nomina le variabili da impostare |
| Reindirizzamento sicuro | Test `SafeRedirectSuccessHandlerTest` |
| Firma dei pagamenti | Test `PaymentSignerTest`; notifica con firma errata respinta in `ShopIT` |
| Generazione dell'hash | Test `HashPasswordTest` (classe `tools.HashPassword`) |
| Segreti non versionati | `git check-ignore -v config/local-secrets.properties .env` deve elencare entrambi; `git ls-files` non deve contenerli |
| Nessun segreto nei documenti | `grep -rniE "(secret|password|api[_-]?key|token)\s*[=:]\s*\S{8,}" docs README.md` non deve trovare valori reali (solo i nomi delle variabili e i segnaposto) |
| Chiave sbagliata | `curl -i -H "X-API-Key: sbagliata" http://localhost:8081/api/v1/kpi/summary` risponde 401 |

## 4. Limiti dichiarati

- **Senza HTTPS, il traffico non è protetto.** L'applicazione parla HTTP: va bene per `localhost`. Per ogni esposizione in rete serve un reverse proxy con certificato; l'applicazione da sola non basta.
- **La porta 8081 dell'applicazione è pubblicata su tutte le interfacce** in `compose.yaml` (il database e i simulatori solo su `127.0.0.1`). Chi la espone deve limitarla, per esempio a `127.0.0.1` dietro un proxy.
- **Nessun limite ai tentativi di login**: non c'è blocco dopo password errate né rallentamento.
- **Utenti e chiavi in un file**, non in un database; il cambio di una password o di una chiave richiede il riavvio. Non c'è recupero password né scadenza.
- **Tre utenti fissi**, uno per ruolo: non c'è gestione di più persone con lo stesso ruolo né tracciamento di chi ha fatto che cosa.
- **Nessun registro di audit** degli accessi e delle operazioni oltre ai log dell'applicazione.
- **Le variabili d'ambiente sono in chiaro** sul PC o nel file `.env`: la protezione è quella del sistema operativo e dei permessi del file. Non c'è un gestore di segreti.
- **La cifratura di n8n** dipende da una chiave nello stesso volume delle credenziali, a meno che non sia passata con `N8N_ENCRYPTION_KEY` da un archivio di segreti.
- **Il simulatore di pagamento non è un servizio sicuro per carte vere** (vedi la pagina sul negozio online).
- **Nessuna revisione di sicurezza indipendente.** I controlli sono quelli del codice e dei test elencati sopra; non sono state fatte prove di intrusione né analisi automatiche delle dipendenze.
