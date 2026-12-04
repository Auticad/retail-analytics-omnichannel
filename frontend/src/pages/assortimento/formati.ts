// Formattazione condivisa dalle pagine Assortimento e Saldi (fase 12-quinquies)

export const intero = new Intl.NumberFormat('it-IT')
export const euro = new Intl.NumberFormat('it-IT', { style: 'currency', currency: 'EUR' })
export const decimale = new Intl.NumberFormat('it-IT', { minimumFractionDigits: 1, maximumFractionDigits: 1 })

export function dataBreve(iso: string | null) {
  if (!iso) return 'n.d.'
  const [a, m, g] = iso.split('-')
  return `${g}/${m}/${a}`
}

// Margine percentuale con un decimale; nullo quando non c'è un costo su cui calcolarlo
export function percento(valore: number | null) {
  return valore === null ? 'n.d.' : `${decimale.format(valore)}%`
}
