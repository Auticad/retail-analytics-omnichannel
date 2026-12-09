# Laboratorio degli scenari estremi (fase 13, giorno 3)

Strumenti per provare previsioni e anomalie su situazioni anomale, **senza toccare i dati di sviluppo**:

- `avvia-lab.ps1`: avvia l'applicazione di laboratorio (database `retail_analytics_lab`, porta 8082, file in `..\dati\lab\csv`).
- `scenari.py`: modifica i file normali del simulatore dei negozi secondo lo scenario, li importa con l'import vero,
  calcola le previsioni e legge anomalie e scostamenti dalle API. `python scenari.py elenco` mostra gli scenari.
- `test_scenari.py`, `test_formato_import.py`: prove delle trasformazioni e del formato dei file (nessuna rete).

Nessun dato e nessuna credenziale nel repository: la chiave API e la password MySQL si passano con variabili d'ambiente
(`RETAIL_API_KEY`, `MYSQL_PWD`) e non si salvano su file. I risultati vanno in `..\dati\lab\risultati`, fuori dal repository.
La procedura completa e' nella guida `fase-13-giorno-3-scenari-estremi.html`.
