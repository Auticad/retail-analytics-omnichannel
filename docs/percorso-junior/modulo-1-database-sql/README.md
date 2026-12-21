# Modulo 1 · Database e SQL

Costruisci la base dati di un piccolo sistema di vendita: quattro tabelle, quattro viste, un indice. Alla fine un comando ti dice, controllo per controllo, se funziona.

**Indice:** [preparazione](#preparazione) · [1. tabelle](#passo-1--le-tabelle) · [2. join e aggregazioni](#passo-2--join-e-aggregazioni) · [3. classifiche](#passo-3--una-classifica-per-gruppo) · [4. indici](#passo-4--un-indice-che-serve-davvero) · [chiusura](#chiusura) · [fonti](#fonti)

## Preparazione

Serve Docker. I comandi sono per PowerShell e si lanciano **dalla cartella di questo modulo**.

```powershell
Copy-Item .env.example .env
notepad .env                      # scrivi una password di sole lettere e numeri, poi salva
docker compose up -d --wait       # aspetta che MySQL accetti davvero gli accessi
docker compose exec db sh /lavoro/strumenti/verifica.sh
```

La prima verifica deve dare **0 controlli superati su 23**, preceduti da un errore `Table 'junior.store' doesn't exist`: non hai ancora scritto nulla. È il punto di partenza.

Perché `--wait`? Una porta aperta non significa un database pronto. Il file `compose.yaml` controlla la salute del servizio con una query vera: leggilo, sono poche righe.

| Comando | A che cosa serve |
|---|---|
| `docker compose exec db sh /lavoro/strumenti/verifica.sh` | Ricrea il database dai tuoi file e lo controlla |
| `docker compose exec db sh /lavoro/strumenti/sql.sh` | Apre il client MySQL per fare prove (`exit` per uscire) |
| `docker compose stop` / `docker compose start` | Ferma e riavvia senza perdere dati |

La verifica **cancella e ricrea** il database `junior` a ogni esecuzione: ciò che crei a mano nel client si perde. Il lavoro va scritto nei file di `esercizi/`.

## Passo 1 · Le tabelle

### La domanda da fare per prima: che cos'è una riga?

La *grana* di una tabella è ciò che rappresenta una sua riga. Qui: un negozio, un articolo, uno scontrino, una riga di scontrino. Se non riesci a dirlo in una frase, la tabella è sbagliata, e ogni somma costruita sopra sarà sospetta.

Nel progetto completo le righe di scontrino stanno nella tabella `sale`, nata quando gli scontrini non esistevano: la migrazione `V5` ha trasformato ogni vecchia vendita in uno scontrino di una riga. Cambiare grana dopo costa caro.

### Scelte tecniche

**Chiave surrogata o naturale.** Lo SKU identifica un articolo, ma è un dato di business: può cambiare formato o essere corretto. La chiave primaria è un `BIGINT` senza significato; lo SKU resta protetto da `UNIQUE`. Il prezzo da pagare è un join in più quando vuoi leggere lo SKU.

**`DECIMAL` e non `DOUBLE` per gli importi.** Prova nel client:

```sql
SELECT 0.1e0 + 0.2e0 = 0.3e0 AS con_double,
       CAST(0.1 AS DECIMAL(10,2)) + CAST(0.2 AS DECIMAL(10,2)) = 0.3 AS con_decimal;
```

Risultato: `0` e `1`. `DOUBLE` è un'approssimazione binaria; `DECIMAL` è esatto.

**`DATETIME` o `TIMESTAMP`.** `TIMESTAMP` converte secondo il fuso della connessione e arriva solo al 2038. `DATETIME` conserva l'ora scritta: per l'ora di uno scontrino, letta in negozio, è ciò che serve. In una rete con più fusi orari la scelta andrebbe rivista.

**I vincoli stanno nel database.** Controllare in Java che la quantità sia positiva è utile per dare un buon messaggio, ma un import da file o una correzione a mano saltano Java. Il vincolo nel database vale per tutti.

**Importo di riga: calcolato o salvato?** Qui non lo salvi: è `quantity * unit_price`, e non può contraddirsi. Il progetto completo salva invece importi e totali, per leggere più in fretta, e deve garantirne la coerenza.

### Consegna

Scrivi in `esercizi/01-schema.sql`. Tutte le colonne sono `NOT NULL` e ogni `id` è `BIGINT`, chiave primaria, `AUTO_INCREMENT`.

| Tabella | Colonne oltre a `id` |
|---|---|
| `store` | `code VARCHAR(10)`, `name VARCHAR(80)`, `city VARCHAR(60)` |
| `product` | `sku VARCHAR(20)`, `name VARCHAR(100)`, `category VARCHAR(60)`, `list_price DECIMAL(10,2)` |
| `sales_transaction` | `store_id BIGINT`, `transaction_number VARCHAR(30)`, `sold_at DATETIME` |
| `transaction_line` | `transaction_id BIGINT`, `product_id BIGINT`, `quantity INT`, `unit_price DECIMAL(10,2)` |

Regole da far rispettare al database:

1. codice del negozio, SKU e numero di scontrino sono univoci;
2. il prezzo di listino è maggiore di zero;
3. la quantità è maggiore di zero;
4. il prezzo di vendita non è negativo (zero è ammesso: un omaggio);
5. non esiste uno scontrino di un negozio inesistente, né una riga senza scontrino o senza articolo.

Lancia la verifica: con questo passo arrivi a **17 su 23**.

### Perché? (rispondi per iscritto)

- Che cosa succede se cancelli un negozio che ha scontrini? È il comportamento che vuoi?
- `unit_price` ripete un'informazione di `product.list_price`. Perché non è un errore?

## Passo 2 · Join e aggregazioni

### Il negozio che non ha venduto

Con `JOIN` un negozio senza scontrini sparisce dal risultato. In un report è il caso peggiore: proprio il negozio con il problema non si vede. `LEFT JOIN` lo conserva, con valori `NULL` da trasformare in zero con `COALESCE`.

### La moltiplicazione delle righe

Unendo scontrini e righe, ogni scontrino compare una volta per riga. Sui dati di prova, per il negozio `S01`:

| righe del join | `COUNT(t.id)` | `COUNT(DISTINCT t.id)` |
|---|---|---|
| 7 | 7 | 5 |

Gli scontrini sono 5. Con lo stesso meccanismo, la media degli importi di riga è 46,46 mentre lo **scontrino medio** (incasso diviso scontrini) è 65,04. Due numeri plausibili, uno solo corretto: nessun messaggio di errore ti avvisa.

### Consegna

Scrivi in `esercizi/02-viste.sql`.

| Vista | Colonne | Regole |
|---|---|---|
| `v_store_revenue` | `store_code`, `revenue` | Tutti i negozi; incasso 0 se non ha venduto |
| `v_store_kpi` | `store_code`, `transactions`, `units`, `revenue`, `upt`, `avg_ticket` | Tutti i negozi. `upt` = pezzi / scontrini, `avg_ticket` = incasso / scontrini, due decimali; `NULL` senza scontrini |
| `v_unsold_products` | `sku` | Articoli mai venduti |

### Perché?

- Perché `upt` di un negozio senza scontrini è `NULL` e non 0?
- Per gli articoli mai venduti, quali differenze ci sono tra `NOT EXISTS`, `LEFT JOIN ... IS NULL` e `NOT IN`? Che cosa fa `NOT IN` se la sottoquery contiene un `NULL`?

## Passo 3 · Una classifica per gruppo

"L'articolo più venduto di ogni negozio" non si risolve con `GROUP BY` e `MAX`: ottieni la quantità massima, ma non sai di quale articolo sia. Le **funzioni finestra** calcolano un valore su un gruppo di righe senza comprimerle.

| Funzione | Con due primi a pari merito restituisce |
|---|---|
| `ROW_NUMBER()` | 1 e 2: uno solo è primo, e va deciso quale |
| `RANK()` | 1 e 1, poi 3 |
| `DENSE_RANK()` | 1 e 1, poi 2 |

### Consegna

Aggiungi a `esercizi/02-viste.sql` la vista `v_top_product_per_store` (`store_code`, `sku`, `units`): **una riga** per ogni negozio che ha venduto. L'articolo è quello con più pezzi; a parità, lo SKU che viene prima in ordine alfabetico.

Senza una regola di spareggio il risultato può cambiare da un'esecuzione all'altra, e un test che a volte passa non serve a nulla.

## Passo 4 · Un indice che serve davvero

Un indice è una copia ordinata di alcune colonne. Accelera le letture e rallenta le scritture: si crea per una domanda precisa, non "per sicurezza".

La domanda: *gli scontrini di un negozio in un intervallo di date*. In un indice composto l'ordine conta: MySQL lo usa a partire dalla prima colonna.

### Consegna

Scrivi in `esercizi/03-indice.sql` un indice su `sales_transaction` adatto alla domanda. La verifica arriva a **23 su 23**.

### Guarda che cosa fa il motore

Nel client, confronta:

```sql
EXPLAIN SELECT id FROM sales_transaction
WHERE store_id = 1 AND sold_at >= '2026-12-01' AND sold_at < '2026-12-03';

EXPLAIN SELECT id FROM sales_transaction
WHERE store_id = 1 AND DATE(sold_at) = '2026-12-01';
```

Con l'indice corretto, la prima query mostra `type = range` e usa entrambe le colonne (`key_len` 13); la seconda mostra `type = ref` e usa solo il negozio (`key_len` 8): la funzione applicata alla colonna impedisce di cercare per data. Con poche righe il tempo non cambia; con milioni sì. I valori possono variare con la versione di MySQL.

### Perché?

- Perché l'intervallo è scritto con `< '2026-12-03'` e non con `<= '2026-12-02'`?
- Per la chiave esterna MySQL aveva creato da sé un indice su `store_id`. Lancia `SHOW INDEX FROM sales_transaction;`: non c'è più. Perché può eliminarlo senza perdere il vincolo?

## Chiusura

- [ ] `verifica.sh` riporta 23 su 23.
- [ ] Hai risposto alle domande "Perché?".
- [ ] Hai fatto la [revisione con l'AI](../supervisione-ai.md).
- [ ] Solo ora: confronta con `soluzioni/`. La soluzione si prova con `docker compose exec db sh /lavoro/strumenti/verifica.sh soluzioni`.

La verifica controlla i risultati sui dati di prova: superarla non dimostra che una query sia giusta su qualunque dato. Prova ad aggiungere un caso che la mette in difficoltà.

## Errori frequenti

| Che cosa vedi | Causa probabile |
|---|---|
| `crea il file .env a partire da .env.example` | Manca `.env` o la password è vuota |
| `Access denied` dopo aver cambiato la password | La password si imposta solo alla prima creazione del volume: rimetti quella precedente |
| `port is already allocated` | La porta 3320 è occupata: cambiala in `compose.yaml` |
| `Failed to open the referenced table` | La tabella riferita va creata prima |
| `... are incompatible` su una chiave esterna | Le due colonne hanno tipi diversi |

## Fonti

Manuale di riferimento MySQL 9.7: [chiavi esterne](https://dev.mysql.com/doc/refman/9.7/en/create-table-foreign-keys.html) · [vincoli CHECK](https://dev.mysql.com/doc/refman/9.7/en/create-table-check-constraints.html) · [DATETIME e TIMESTAMP](https://dev.mysql.com/doc/refman/9.7/en/datetime.html) · [funzioni finestra](https://dev.mysql.com/doc/refman/9.7/en/window-functions-usage.html) · [indici composti](https://dev.mysql.com/doc/refman/9.7/en/multiple-column-indexes.html)
