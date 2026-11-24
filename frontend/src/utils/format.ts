const euro0 = new Intl.NumberFormat('it-IT', { style: 'currency', currency: 'EUR', maximumFractionDigits: 0 })
const euro2 = new Intl.NumberFormat('it-IT', { style: 'currency', currency: 'EUR' })
const intero = new Intl.NumberFormat('it-IT')
const unDecimale = new Intl.NumberFormat('it-IT', { minimumFractionDigits: 1, maximumFractionDigits: 1 })
const dueDecimali = new Intl.NumberFormat('it-IT', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export const formatEuro = (valore: number, decimali = false): string => (decimali ? euro2 : euro0).format(valore)
export const formatNumero = (valore: number): string => intero.format(valore)
export const formatPercent = (valore: number): string => `${unDecimale.format(valore)} %`
// UPT e tassi di conversione online (intorno al 2%) hanno bisogno di due decimali
export const formatDecimale = (valore: number): string => dueDecimali.format(valore)
export const formatPercent2 = (valore: number): string => `${dueDecimali.format(valore)} %`

// '2026-10-31' -> '31/10/2026' senza passare da Date (evita problemi di fuso orario)
export const formatData = (iso: string): string => iso.split('-').reverse().join('/')
