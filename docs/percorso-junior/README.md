# Percorso per sviluppatori junior

Quattro moduli per costruire con le proprie mani, in piccolo, le basi di retail-analytics: database, API, test, pagina web.

Non è la documentazione del progetto finito (quella sta nelle altre pagine di `docs/`). Qui si spiega **come ci si arriva e perché si sceglie così**, e il codice lo scrivi tu.

## A chi serve

A chi conosce le basi di Java, Spring Boot, React e SQL e non ha ancora messo insieme un'applicazione intera.

## Che cosa ottieni alla fine

Partendo da una cartella vuota: un database MySQL, un'API Spring Boot, una pagina React che la usa, e i test che dimostrano che funziona.

## Moduli

| N. | Modulo | Che cosa costruisci | Criterio di completamento | Stato |
|---|---|---|---|---|
| 1 | [Database e SQL](modulo-1-database-sql/README.md) | Quattro tabelle, quattro viste, un indice | La verifica riporta tutti i controlli superati | Disponibile |
| 2 | API REST con Spring Boot | Migrazioni Flyway, lettura e inserimento di uno scontrino, KPI per negozio | Le risposte dell'API coincidono con le viste del modulo 1 | Da scrivere |
| 3 | Test | Test unitari, dello strato web e di integrazione con Testcontainers | I test falliscono se si rompe una regola di calcolo | Da scrivere |
| 4 | Pagina React | Tabella dei KPI con TypeScript e Vite | La pagina mostra le stesse cifre dell'API; typecheck e build senza errori | Da scrivere |

Versioni di riferimento, le stesse del progetto: MySQL 9, Java 21, Spring Boot 4.1, React con TypeScript e Vite.

## Come si lavora

1. **Leggi** la parte di teoria di un passo.
2. **Scrivi** l'esercizio, senza aprire la cartella `soluzioni/`.
3. **Verifica** con il comando del modulo: l'esito è oggettivo.
4. **Fatti rivedere le scelte** dall'AI con i [prompt di supervisione](supervisione-ai.md).
5. **Confronta** con la soluzione solo quando la verifica è superata.

I test dicono se funziona. Non dicono se è una buona scelta: per quello serve il passo 4.

## Scelte del percorso e alternative scartate

| Scelta | Alternativa scartata | Motivo |
|---|---|---|
| Esercizi guidati con soluzione separata | Codice completo da ricopiare | Ricopiando non si impara a decidere |
| Stesso dominio del progetto (negozi, articoli, scontrini) | Un esempio generico | Il passaggio al progetto vero diventa diretto |
| Un database separato, sulla porta 3320 | Riusare il database del progetto | Un errore in un esercizio non deve toccare altri dati |
| Verifiche eseguibili | Autovalutazione | Un risultato atteso non si discute |
| SQL prima di Java | Partire da JPA | Chi non sa che SQL viene generato non sa correggerlo |

## Regole

- Nessuna password nei file versionati: stanno in un `.env`, che Git ignora.
- Tutti i dati sono inventati.
