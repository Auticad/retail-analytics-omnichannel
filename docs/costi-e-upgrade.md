# Costi e upgrade

Le funzioni del progetto che richiedono una spesa o un piano superiore a quello in uso, e quelle che si sono evitate per questo motivo. Serve a due cose: sapere che cosa costerebbe una funzione prima di promettersela, e ricordare perché una strada è stata scartata.

Come le altre pagine di `docs/`, ha quattro parti: [panoramica](#1-panoramica), [decisioni e motivi](#2-decisioni-e-motivi), [come si verifica](#3-come-si-verifica) e [limiti dichiarati](#4-limiti-dichiarati).

## 1. Panoramica

| Idea o servizio | Che cosa richiede | Stato | Fonte e data |
|---|---|---|---|
| Esportare le pagine di Power BI in immagine o PDF dal ciclo serale | Un'area di lavoro su capacità Premium, Embedded o Fabric; non è supportata con Premium Per User. Con la licenza Pro in uso non è possibile | Non adottata: il blocco serale lo genera l'applicazione | [Microsoft Learn, Export Power BI report to file](https://learn.microsoft.com/power-bi/developer/embedded/export-to), 16/12/2026 |
| Invio dell'email di Power BI al posto di quella di n8n | Una licenza che consenta la consegna della sottoscrizione; con quella in uso non parte | Non adottata: l'email la manda n8n | [README esteso](README-esteso.md), sezione «Ciclo serale» (non riverificata il 16/12) |
| Più di 8 aggiornamenti al giorno del modello via API | Il limite giornaliero è condiviso con gli aggiornamenti pianificati (8 secondo il [README esteso](README-esteso.md)); una capacità dedicata ha limiti più alti, non verificati | Rispettato; le prove manuali a fine giornata lo consumano | [README esteso](README-esteso.md), sezione «Ciclo serale» |
| Meteo reale per un uso commerciale | Il servizio gratuito di Open-Meteo è solo per uso non commerciale, sotto 10.000 chiamate al giorno e con attribuzione CC BY 4.0; per usi commerciali serve un piano a pagamento | Non necessaria oggi: il progetto è dimostrativo e non commerciale | [Open-Meteo, termini d'uso](https://open-meteo.com/en/terms), 16/12/2026 |
| Chat con fonti esterne | Un modello linguistico a pagamento (OpenAI, predefinito `gpt-6-luna`, circa 0,10 $ in ingresso e 0,50 $ in uscita per milione di token contro 1 $ e 5 $ di `gpt-6.1-terra`): ricarica automatica di 10 € sotto i 5 €, avviso a 2 €, limite di spesa per le prove di 5 €. Il meteo arriva da Open-Meteo gratuito (non commerciale, meno di 10.000 chiamate al giorno, attribuzione CC BY 4.0); in prova le richieste esterne sono al massimo 20 al giorno | Di prova: spenta per impostazione predefinita e disattivata il 30/12 | Piano di sviluppo, fase 15; listino letto il 21/12/2026 |
| Indice Istat delle vendite al dettaglio nella chat | Nessun costo: il servizio SDMX di IstatData è gratuito e i dati hanno licenza CC BY 4.0 (basta citare la fonte). Il limite di richieste del servizio non è stato verificato; l'applicazione ne fa una ogni 12 ore | Realizzata nella fase 15-bis, spenta di base come il resto della chat di prova | Decisione del 21/12/2026 (sera) |
| Altre tendenze di mercato nella chat (ricerche, mode, prezzi dei concorrenti) | Un servizio a pagamento per le tendenze di ricerca e i prezzi dei concorrenti | Non realizzata: la chat risponde «dato non disponibile» | Decisione del 21/12/2026 |
| Assistente KPI con Claude Sonnet 5.5 (Anthropic) | Un credito promozionale di 100 $ riscattato il 16/12/2026, con scadenza l'8/01/2027 (dati riferiti dal titolare). Tariffa attesa 2 $ in ingresso e 10 $ in uscita per milione di token, da riverificare sulla pagina dei prezzi. Stima con ipotesi del progetto, non misurata: circa 0,011 $ per chiamata con 3.000 token in ingresso e 500 in uscita | Di prova: il fornitore predefinito resta OpenAI. Dopo l'8/01 la chiave va eliminata o ricaricata; decisione il 31/12 | Decisione del 16/12/2026 |
| Server pubblico per la demo | Server Hetzner Cloud CX23, circa 7,31 € al mese con fatturazione oraria, oltre il tetto iniziale di 5 € per due mesi al massimo | In corso, con promemoria di cancellazione il 10/01/2027; il prezzo va riverificato | Decisione del 14/12/2026 |

Una capacità Fabric per esportare le pagine non è stata quotata: il prezzo non è stato verificato e non rientra nel tetto di spesa del progetto.

## 2. Decisioni e motivi

- **Il blocco serale lo genera l'applicazione, non Power BI.** Usa gli stessi servizi delle API, quindi le cifre sono quelle del resto del progetto, e funziona con la licenza Pro. Il collegamento nell'email porta alla pagina giusta del report; il grafico allegato è quello dell'applicazione.
- **Ogni idea scartata per costo si annota qui.** Il criterio è semplice: se una funzione richiede un piano superiore o una spesa nuova, finisce in questa tabella con il motivo e la data della verifica, prima di essere rinviata.
- **Il tetto di spesa è dichiarato e le deroghe sono scritte.** Il server pubblico supera il tetto iniziale di 5 € al mese: è una scelta consapevole del 14/12, con una data di verifica.
- **Il meteo sintetico resta disponibile.** La colonna `source` di `weather_daily` distingue il dato reale (`OPEN-METEO`) da quello sintetico: senza il servizio esterno o con un uso non ammesso dalla licenza, il progetto continua a funzionare.

## 3. Come si verifica

| Controllo | Procedura | Esito atteso |
|---|---|---|
| Requisiti di esportazione di Power BI | Rileggere la pagina Microsoft Learn citata sopra | Capacità Premium, Embedded o Fabric richiesta |
| Termini di Open-Meteo | Rileggere la pagina dei termini d'uso | Uso gratuito solo non commerciale; chiamate sotto 10.000 al giorno |
| Prezzo del server | Controllare il listino del fornitore e la fattura | Importo mensile coerente con la riga della tabella |
| Spesa della chat esterna | Controllare il saldo e il limite mensile nel pannello del fornitore | Nessuna ricarica non prevista |

Va rifatto prima di ogni decisione che riguarda costi e, in ogni caso, prima del 31/12 (decisione sui servizi a pagamento) e del 10/01/2027 (promemoria del server).

## 4. Limiti dichiarati

- **I prezzi non sono tutti indicati.** Solo il server e le soglie della chat sono cifre del progetto; per le capacità di Power BI e i piani di Open-Meteo non si riportano importi, perché cambiano e non sono stati verificati.
- **Le fonti sono di terze parti** e possono cambiare senza preavviso: la data accanto a ogni riga è quella dell'ultima lettura. Le righe del [README esteso](README-esteso.md) non sono state riverificate.
- **Non è una valutazione legale.** La distinzione fra uso commerciale e non commerciale è quella dichiarata dal fornitore; chi usa il progetto in un contesto d'impresa deve leggerne i termini.
- **L'attribuzione di Open-Meteo.** Il preambolo della chat e il piè di pagina di ogni risposta con il meteo la dichiarano; non è stato verificato che anche le pagine con i dati meteo e le previsioni dell'applicazione la mostrino.
- **L'elenco è parziale.** Contiene le funzioni discusse finora; l'hardware sperimentale (sensori e terminale POS con ESP32) non è ancora valutato.
