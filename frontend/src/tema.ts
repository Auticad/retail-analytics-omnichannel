// Restyling con Tabler: colori dei grafici. Recharts scrive i colori come attributi SVG, che non leggono le
// variabili CSS (--tblr-primary...): qui gli equivalenti esadecimali della tavolozza di Tabler.
export const COLORI = {
  primario: '#066fd1', // blu Tabler, come pulsanti e menu
  scuro: '#182433', // testo scuro di Tabler: linee di confronto (obiettivo, conversione)
  verde: '#2fb344',
  rosso: '#d63939',
  griglia: '#e6e7e9',
} as const
