import type { ForecastRow, Misura } from '../api/retail'

/**
 * Soglie predefinite dello scostamento in percentuale, decise l'8/12/2026 sui dati di 8 settimane (672 righe per
 * misura): sulla previsione mostrata superano il 25% circa un quarto delle righe delle vendite e il 20% circa un
 * sesto di quelle degli ingressi. Sotto queste soglie si segnala soprattutto la variabilità normale.
 */
export const SOGLIA_PREDEFINITA: Record<Misura, number> = { vendite: 25, ingressi: 20 }

/** Valori fra cui sceglie il selettore; deve contenere le soglie predefinite. */
export const SOGLIE_SCELTA = [10, 15, 20, 25, 30, 35, 40, 50]

/** Giorni completi mostrati: gli ultimi due, con il consuntivo di tutti i negozi. */
export const GIORNI_MOSTRATI = 2

/**
 * Tetto di righe della vista «solo oltre la soglia». Oggi 12 negozi per 2 giorni fanno 24 righe: il tetto non
 * scatta mai, ma resta come costante per quando i negozi aumenteranno.
 */
export const MAX_RIGHE = 24

/** Gli ultimi giorni in cui ogni riga ha il consuntivo, dal più recente. Un giorno con un negozio senza dati non conta. */
export function ultimiGiorniCompleti(righe: ForecastRow[], quanti = GIORNI_MOSTRATI): string[] {
  const completo = new Map<string, boolean>()
  for (const r of righe) completo.set(r.date, (completo.get(r.date) ?? true) && r.actual !== null)
  return [...completo]
    .filter(([, ok]) => ok)
    .map(([data]) => data)
    .sort()
    .reverse()
    .slice(0, quanti)
}

/** Le righe dei giorni indicati: prima il giorno più recente, poi il codice del negozio. */
export function righeDeiGiorni(righe: ForecastRow[], giorni: string[]): ForecastRow[] {
  const scelti = new Set(giorni)
  return righe
    .filter((r) => scelti.has(r.date))
    .sort((a, b) => b.date.localeCompare(a.date) || a.storeCode.localeCompare(b.storeCode))
}

/** Come il server (ABS(scostamento) > soglia): la soglia stessa non conta; senza scostamento non si segnala. */
export function oltreSoglia(r: ForecastRow, soglia: number): boolean {
  return r.deviationPercent !== null && Math.abs(r.deviationPercent) > soglia
}

/** Le righe oltre la soglia, dal maggiore scostamento, fino al tetto; totale = quante erano prima del taglio. */
export function soloOltreSoglia(
  righe: ForecastRow[],
  soglia: number,
  tetto = MAX_RIGHE,
): { righe: ForecastRow[]; totale: number } {
  const sopra = righe
    .filter((r) => oltreSoglia(r, soglia))
    .sort((a, b) => Math.abs(b.deviationPercent ?? 0) - Math.abs(a.deviationPercent ?? 0))
  return { righe: sopra.slice(0, tetto), totale: sopra.length }
}
