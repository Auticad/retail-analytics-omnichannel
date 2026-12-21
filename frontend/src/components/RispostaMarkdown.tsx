import ReactMarkdown, { type Components } from 'react-markdown'
import remarkGfm from 'remark-gfm'

// Fase 13 C-1 bis: la risposta dell'assistente è markdown (titoli, elenchi, grassetti, tabelle).
// Il testo arriva da un modello: react-markdown non esegue HTML grezzo (resta testo) e qui in più
// - le immagini sono escluse (un'immagine markdown farebbe una richiesta a un indirizzo scelto dal modello);
// - fase 15: nemmeno i link sono cliccabili. Un indirizzo scritto dal modello resta testo da copiare nel browser,
//   così una fonte esterna non può portare la persona su un sito con un clic (decisione del 20-21/12).
const ELEMENTI_ESCLUSI = ['img']

const COMPONENTI: Components = {
  // il testo del link resta visibile; se l'indirizzo è diverso dal testo lo si mostra tra parentesi, senza <a>
  a: ({ href, children }) => {
    const testo = typeof children === 'string' ? children : ''
    const mostraIndirizzo = href && testo && testo !== href
    return (
      <span>
        {children}
        {mostraIndirizzo ? ` (${href})` : ''}
      </span>
    )
  },
  // le tabelle larghe scorrono in orizzontale invece di allargare la scheda
  table: ({ children }) => (
    <div className="table-responsive">
      <table className="table table-sm">{children}</table>
    </div>
  ),
}

const SOLO_HTTP = /^https?:\/\//i

// Qualunque altro schema (javascript:, data:, mailto:...) diventa un indirizzo vuoto; http/https resta solo testo
const trasformaUrl = (url: string): string => (SOLO_HTTP.test(url) ? url : '')

export default function RispostaMarkdown({ testo }: { testo: string }) {
  return (
    <div className="risposta risposta-md">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        disallowedElements={ELEMENTI_ESCLUSI}
        components={COMPONENTI}
        urlTransform={trasformaUrl}
      >
        {testo}
      </ReactMarkdown>
    </div>
  )
}
