# Front-end React di retail-analytics

Interfaccia React (Vite, TypeScript con migrazione graduale, React Router) che usa le API REST del progetto: gestione dei negozi e dashboard KPI.
La guida completa è `guide/05-frontend-react.html`.

## Avvio in sviluppo

1. Avvia il backend (porta 8081) come descritto nel README principale.
2. In questa cartella:

   ```powershell
   npm install      # solo la prima volta
   npm run dev      # http://localhost:5173/app/
   ```

Il proxy di Vite (`vite.config.js`) inoltra le chiamate `/api` a `http://localhost:8081`: il backend non richiede configurazione CORS.

## Script

| Comando | Effetto |
|---|---|
| `npm run dev` | server di sviluppo con ricaricamento a caldo, su `/app/` |
| `npm run api:types` | genera `src/api/schema.d.ts` da `openapi/openapi.json` |
| `npm run typecheck` | controllo dei tipi TypeScript |
| `npm run lint` | analisi statica con Oxlint |
| `npm run build` | controllo dei tipi e build ottimizzata in `dist/` |
| `npm run preview` | serve localmente la build |
| `npm run demo:snapshot` | salva in `public/demo/` le risposte delle API per la demo (backend avviato) |
| `npm run build:demo` | build in modalità demo per GitHub Pages, percorso base `/retail-analytics/` |
| `npm run preview:demo` | serve localmente la build demo su `http://localhost:4173/retail-analytics/` |

## Demo statica

In modalità demo (`vite build --mode demo`) il client non chiama le API: legge i file JSON di `public/demo/`,
mostra un avviso in cima alla pagina, offre tre periodi predefiniti nella dashboard e rifiuta le operazioni di
scrittura. La pubblicazione su GitHub Pages è descritta nel README principale.

## Contratto delle API e tipi

`openapi/openapi.json` è il contratto delle API. Lo scrive il test di integrazione
`esportaIlContrattoOpenApiPerIlFrontEnd` durante `.\mvnw.cmd verify` (dalla radice del progetto, con Docker avviato).
`npm run api:types` ne ricava i tipi TypeScript in `src/api/schema.d.ts`: se un DTO Java cambia, il codice
TypeScript che usa il campo modificato non compila più. Entrambi i file vanno salvati su Git.
