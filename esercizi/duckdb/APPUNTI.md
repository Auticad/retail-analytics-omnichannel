# Appunti DuckDB e Parquet

Data: 08/12/2026 Durata effettiva di M1 / M2 / M3: circa 20 minuti in totale
## Risultati (da incollare dagli script)

M1 - righe e dimensioni esportate:

| tabella | righe | MB (Parquet) |
store                        13 righe      0.00 MB     0.3 s
sales_transaction     1,034,888 righe      9.73 MB     5.1 s
sale                  1,844,841 righe     21.42 MB    12.7 s
store_traffic            92,856 righe      0.13 MB     0.2 s

M2 - controlli (OK / DIFF), esito di `02_confronto.py`: 9 controlli, 0 differenze.

M3 - dimensioni e tempi (mediana di 5 prove):

Dimensioni (MB)
tabella                    CSV   Parquet  rapporto
store                      0.0       0.0      0.5x
sales_transaction        102.6       9.7     10.6x
sale                     121.7      21.4      5.7x
store_traffic              1.7       0.1     13.0x

Tempi mediani di 'SELECT year(sale_date) AS anno, sum(amount) AS importo, count(*) AS righe...' su sale (5 prove)
MySQL           1879 ms
CSV              350 ms
Parquet           11 ms

M3-bis - stessa aggregazione, MySQL eseguito da solo (`python 04_mysql_nativo.py`, mediana di 5 prove):
MySQL da solo (mysql_query)          973 ms
MySQL tramite estensione            1846 ms
CSV                                  344 ms
Parquet                               12 ms
Risultati identici su tutte le sorgenti: si
Tempo di MySQL da solo diviso tempo di Parquet: 81.0

## Che cosa ho capito (3-5 righe, parole mie)

- Parquet e' un formato a colonne: invece di salvare i dati riga per riga come il CSV, 
   raggruppa i valori per singola colonna. Questo permette di comprimerli molto meglio 
   (riducendo il peso fino a 13 volte nei nostri test) e di leggere dal disco solo le 
   colonne strettamente necessarie alla query (sale_date e amount), ignorando tutto il resto.
  
- DuckDB legge il file senza server: è un motore analitico in-process che gira direttamente 
   dentro lo script Python senza bisogno di installare o mantenere attivo un server separato come MySQL. 
   Legge e analizza i file Parquet direttamente dal disco sfruttando al massimo la CPU, portando il tempo della query a soli 11 ms.
   
- Quando conviene Parquet rispetto a MySQL e quando no: Parquet conviene enormemente per l'analisi dati, 
   la reportistica e le aggregazioni su grandi volumi di storici (OLAP), dove serve velocità di lettura e poco spazio su disco. 
   Non conviene invece per le applicazioni operative quotidiane (OLTP) che richiedono frequenti modifiche, 
   inserimenti o cancellazioni di singole righe in tempo reale, 
   perché i file Parquet sono immutabili e vanno riscritti per essere aggiornati.

## Limiti e problemi incontrati

• Immutabilità dei file (niente modifiche puntuali): Parquet è pensato per la sola lettura. A differenza di MySQL, non permette di eseguire UPDATE o DELETE su singole righe: per aggiornare anche un solo dato è necessario riscrivere l'intero file (o la singola partizione).
• Inadatto alle operazioni transazionali (OLTP): Non gestisce la concorrenza di più utenti che scrivono contemporaneamente né garantisce le proprietà ACID tipiche di un database relazionale; non può quindi sostituire MySQL per registrare vendite in tempo reale alle casse.
• Costo iniziale di esportazione (ETL): I 11 ms della query su sale sono eccezionali, ma non tengono conto dei 12,7 secondi necessari per estrarre i dati da MySQL e generare il file Parquet. Ha senso solo se il file viene poi interrogato più volte.
• Dipendenza da strumenti esterni per la lettura: A differenza del CSV, un file Parquet è binario e non può essere aperto con un semplice editor di testo o doppio clic; richiede librerie o motori specifici (come DuckDB, Pandas o Spark) per essere ispezionato.
• Overhead su tabelle minuscole: Come si nota nella tabella store (solo 13 righe), Parquet non porta alcun vantaggio di compressione (0.5x rispetto al CSV) perché i metadati salvati nell'intestazione del file pesano quasi quanto i dati stessi.

## Prossimo passo, se c'e'

- ...
