import ReactMarkdown, { type Components } from 'react-markdown'
import remarkGfm from 'remark-gfm'

// Fase 13 C-1 bis: la risposta dell'assistente è markdown (titoli, elenchi, grassetti, tabelle).
// Il testo arriva da un modello: react-markdown non esegue HTML grezzo (resta testo) e qui in più
// - le immagini sono escluse (un'immagine markdown farebbe una richiesta a un indirizzo scelto dal modello);
// - i link sono ammessi solo http/https e si aprono in una nuova scheda senza passare il referrer.
const ELEMENTI_ESCLUSI = ['img']

const COMPONENTI: Components = {
  // un link con schema non ammesso arriva senza indirizzo: resta il solo testo
  a: ({ href, children }) =>
    href ? (
      <a href={href} target="_blank" rel="noopener noreferrer">
        {children}
      </a>
    ) : (
      <span>{children}</span>
    ),
  // le tabelle larghe scorrono in orizzontale invece di allargare la scheda
  table: ({ children }) => (
    <div className="table-responsive">
      <table className="table table-sm">{children}</table>
    </div>
  ),
}

const SOLO_HTTP = /^https?:\/\//i

// Qualunque altro schema (javascript:, data:, mailto:...) diventa un indirizzo vuoto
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
