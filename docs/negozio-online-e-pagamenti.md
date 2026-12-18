# Negozio online e pagamenti

Come nasce una vendita: dal carrello alla riga di vendita, con i tre modi di pagare (contanti, carta tramite il simulatore, terminale POS) e le regole che impediscono di registrare una vendita non pagata. Tutto è **simulato**: nessun pagamento è reale e nessun dato di carta viene conservato.

I numeri di vendita che ne derivano sono descritti in [kpi.md](kpi.md); le protezioni (firme, ruoli, segreti) in [sicurezza.md](sicurezza.md); le tabelle in [architettura-e-dati.md](architettura-e-dati.md).

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

### Canali e metodi di pagamento

| Canale | Chi lo usa | Metodi ammessi | Accesso |
| --- | --- | --- | --- |
| `STORE` (cassa del negozio fisico) | CASSA, MANAGER, ADMIN | Contanti, carta (simulatore), terminale POS | Serve il login; senza ruolo adatto la richiesta è respinta (401 o 403) |
| `ONLINE` (negozio WEB01) | Pubblico | Solo carta (simulatore) | Libero: catalogo, carrello, eventi del funnel |

Online non si paga in contanti né col POS, e servono i dati del cliente. La regola "il canale `STORE` richiede un utente di negozio" sta nel controller e non nella configurazione di sicurezza, perché dipende da un campo del corpo della richiesta.

### Il carrello

Una richiesta `POST /api/v1/shop/checkouts` crea un **carrello** (`checkout`, con le sue righe) e lo porta a uno di questi stati:

| Stato | Significato |
| --- | --- |
| `PENDING` | In attesa dell'esito del pagamento |
| `PAID` | Pagato: esiste lo scontrino (`sales_transaction`) e una riga di `sale` per ogni articolo |
| `DECLINED` | Pagamento rifiutato: nessuna vendita |
| `CANCELLED`, `EXPIRED` | Solo con il POS: operazione annullata, oppure nessun esito entro 90 secondi |

Lo stato si legge con `GET /api/v1/shop/checkouts/{id}`.

### Prezzi: il server decide

Il browser propone, il server ricalcola ogni riga:

- il **listino** viene sempre dal catalogo;
- un prezzo diverso dal listino è accettato solo con un **motivo** (`priceReason`);
- i **codici promozionali** sono sconti percentuali su tutte le righe: `BENVENUTO10` (10%), `SPORT15` (15%), `FEDELTA20` (20%); un codice sconosciuto è respinto;
- in negozio l'articolo deve essere nell'**assortimento** del negozio;
- la data della vendita non può precedere l'apertura del negozio né essere futura (tolleranza di 10 minuti); il negozio deve essere attivo.

### I tre percorsi

```
Contanti (solo negozio)
  cassa ─► checkout ─► scontrino e righe nella stessa transazione ─► resto calcolato dal server

Carta (simulatore, negozio e online)
  checkout ─► PENDING ─► link firmato al simulatore (:8090) ─► l'utente inserisce la carta sul simulatore
           ─► il simulatore notifica il backend (firma HMAC) ─► APPROVED: scontrino  |  DECLINED: nessuna vendita
           ─► ritorno alla pagina dell'esito

Terminale POS (solo negozio)
  checkout ─► PENDING (scade dopo 90 s) ─► richiesta firmata al terminale (:8091)
           ─► carta e PIN si digitano sul terminale ─► esito firmato al backend
           ─► APPROVED: scontrino  |  DECLINED, CANCELLED, EXPIRED: nessuna vendita
```

**Simulatore di carta.** Carte di prova: `9000000000000019` (fondi insufficienti), `9000000000000027` (carta bloccata), `9000000000000035` (rifiutata dalla banca); qualunque altro numero valido secondo l'algoritmo di Luhn viene approvato; una carta scaduta è rifiutata. La notifica al backend è ritentata fino a tre volte.

**Terminale POS.** Il contactless chiede il PIN solo oltre 50,00 euro; i tentativi di PIN sono 3. L'esito contiene soltanto modalità di lettura (chip, contactless, banda), codice di autorizzazione e se il PIN è stato verificato.

### Dopo la vendita

Lo scontrino alimenta gli stessi KPI delle vendite importate dai file dei negozi. Il funnel del negozio online (sessione, prodotto visto, carrello, checkout, pagamento, ordine) si costruisce dagli eventi inviati a `POST /api/v1/events` e dall'acquisto completato.

### Indirizzi

In locale il simulatore sta su `localhost:8090` e il terminale su `localhost:8091`. Su un server pubblico gli indirizzi di ritorno e di notifica devono diventare indirizzi pubblici: `PAYMENT_SIMULATOR_URL`, `PAYMENT_RETURN_URL`, `PAYMENT_NOTIFY_URL`, `POS_NOTIFY_URL` (variabili di `compose.yaml`).

## 2. Decisioni e motivi

| Decisione | Motivo |
| --- | --- |
| **Lo scontrino nasce solo dopo l'esito `APPROVED`** | Un carrello non pagato non deve mai contare come vendita: rifiutato, annullato e scaduto lasciano la traccia del pagamento e nessuna riga in `sale` |
| **Prezzi e totali ricalcolati dal server** | Chi controlla il browser non può abbassare un prezzo né l'importo da pagare |
| **Link di pagamento firmato** (riferimento, importo e indirizzo di ritorno) | Il browser non può cambiare l'importo né dirottare il ritorno |
| **Notifica dell'esito firmata con HMAC-SHA256** e confronto a tempo costante | Nessuno può dichiarare pagato un carrello: il segreto lo conoscono solo i due server |
| **Segreti diversi per carta e POS** (`PAYMENT_SECRET`, `POS_SECRET`) | La firma del simulatore di carta su un messaggio del terminale viene respinta (401): un segreto compromesso non vale per l'altro canale |
| **Notifica idempotente** | Lo stesso esito ripetuto, o un secondo esito per un carrello già chiuso, restituisce lo stato attuale senza creare nulla; il carrello è bloccato (`lockCheckout`) durante l'elaborazione e il riferimento del fornitore è unico nel database (`uk_payment_reference`) |
| **Controllo dell'importo** | Un esito approvato con importo diverso dal totale del carrello è respinto (409) |
| **Dati di carta e PIN solo sul simulatore e sul terminale** | Non attraversano mai il backend e non sono conservati né scritti nei log: il database non contiene numeri di carta |
| **Richiesta al terminale dopo la chiusura della transazione** | Un terminale veloce potrebbe notificare prima che il carrello sia visibile nel database; l'ordine garantisce che esista già |
| **Un solo pagamento alla volta per terminale, scadenza "pigra"** | Il terminale viene riservato con un blocco di riga; i carrelli scaduti si chiudono quando qualcuno li legge o prova a riservare il terminale, senza un processo in sottofondo |
| **Pagamento POS oltre la scadenza: carrello `EXPIRED`, nessuna vendita, risposta 409 e avviso nel log** | Se il terminale ha autorizzato un pagamento che la cassa non registra più, serve uno storno sul terminale: il sistema lo segnala invece di nasconderlo |
| **Contactless senza PIN fino a 50 euro, 3 tentativi di PIN** | Riproduce il comportamento tipico dei terminali reali, per provare i casi di rifiuto |

## 3. Come si verifica

| Che cosa | Come |
| --- | --- |
| Percorso completo con contanti, carta approvata e rifiutata, notifica ripetuta, firma errata, prezzo modificato senza motivo | Test `ShopIT` |
| Percorso con il terminale: approvazione, rifiuto, scadenza, approvazione tardiva, doppia notifica | Test `PosPaymentIT`, `PosSettlementTest`, `PosTerminalClientTest` |
| Firma e confronto a tempo costante | Test `PaymentSignerTest` |
| Il contratto del POS è uguale nel backend (Java) e nel terminale (Node.js) | Test `PosContractTest` e i test del terminale (`server.test.mjs`, `terminal.test.mjs`) sugli stessi vettori di prova, `pos-terminal/contract-vectors.json` |
| Nessun dato di carta nel database | Test `ShopIT.nessunaColonnaPerIlNumeroDiCarta`; a mano, `SHOW COLUMNS FROM payment;` mostra esito, importo, riferimento del fornitore, contanti ricevuti e resto, e per il POS modalità di lettura e codice di autorizzazione: nessuna colonna per numero, scadenza, CVV o PIN |
| Il simulatore è raggiungibile | `GET http://localhost:8090/health` e `GET http://localhost:8091/health` |
| Una notifica con firma errata è respinta | Inviare a `POST /api/v1/payments/notify` un esito con `X-Signature` sbagliata: risposta 401, nessuna vendita |
| Regole di validazione dell'indirizzo | Test `ItalianProvincesTest`, `CustomerRequestTest` |

## 4. Limiti dichiarati

- **Tutto è simulato.** Non c'è un fornitore di pagamenti reale, non c'è 3-D Secure, non ci sono rimborsi, storni automatici né contabilità degli incassi. Un'approvazione tardiva del POS richiede lo storno a mano sul terminale.
- **Il simulatore non è un servizio sicuro per carte vere.** Va usato solo con le carte di prova: è una pagina HTML senza le garanzie di un fornitore certificato PCI.
- **Nessuna gestione dei resi** nel canale di cassa né nei file dei negozi.
- **Un solo terminale per negozio** e un solo pagamento alla volta; senza risposta del terminale il carrello scade da solo dopo 90 secondi.
- **Codici promozionali fissi nel codice**, non gestiti da un'anagrafica; lo sconto è uguale per tutte le righe.
- **Nessuna spedizione, magazzino o disponibilità online.** L'ordine online non scala giacenze e non ha stato di evasione.
- **Dati personali dei clienti online.** I dati di consegna sono salvati nella tabella dei clienti. Al manager la pagina "Dati grezzi" li mostra mascherati, ma nel database sono in chiaro: per un uso reale servirebbero cifratura, informativa e tempi di conservazione.
- **Il canale online ha i dati che il generatore produce:** sessioni e funnel dello storico non vengono da visitatori reali.
- **Notifica di pagamento pubblica per necessità**: l'endpoint è raggiungibile senza login ed è protetto solo dalla firma; con un segreto debole o noto non sarebbe protetto (per questo l'avvio fuori da `dev` e `test` si rifiuta con i segreti predefiniti, vedi [sicurezza.md](sicurezza.md)).
- **Vendite retrodatate.** Il campo «Data e ora della vendita» (`businessDateTime` nell'API) serve a simulare giorni precedenti per demo e test: non è una funzione fiscale, perché in un sistema di cassa reale una vendita non si retrodata.
