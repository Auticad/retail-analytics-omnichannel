// Patch 7.1: controllo dei dati del cliente nel browser, prima dell'invio.
// Le espressioni e i messaggi sono gli stessi di InputRules.java e CustomerRequest.java: se ne cambi uno,
// cambia anche l'altro. Qui servono solo a dare l'errore subito; la verifica vera la fa il server.

export interface DatiCliente {
  firstName: string
  lastName: string
  email: string
  addressLine: string
  postalCode: string
  city: string
  province: string
  privacyConsent: boolean
}

export type CampoCliente = keyof DatiCliente

const NOME = new RegExp("^\\p{L}(?:[\\p{L}'’ ./-]*[\\p{L}.])?$", 'u')
const CAP = /^\d{5}$/
const INDIRIZZO = new RegExp('^(?=.*\\p{L})(?=.*(?:\\d|\\b[sS]\\.?[nN]\\.?[cC]\\b)).*$', 'u')
const EMAIL = /^[^@\s]+@(?:[^@\s.]+\.)+[^@\s.]{2,}$/

// Primo errore del campo, oppure null. Il valore arriva già senza spazi esterni.
function errore(campo: CampoCliente, valore: string, sigle: ReadonlySet<string>): string | null {
  switch (campo) {
    case 'firstName':
      if (!valore) return 'Il nome è obbligatorio'
      return valore.length <= 60 && NOME.test(valore) ? null : 'Il nome contiene caratteri non ammessi'
    case 'lastName':
      if (!valore) return 'Il cognome è obbligatorio'
      return valore.length <= 60 && NOME.test(valore) ? null : 'Il cognome contiene caratteri non ammessi'
    case 'email':
      if (!valore) return "L'email è obbligatoria"
      return valore.length <= 120 && EMAIL.test(valore) ? null : 'Email non valida: controlla il dominio (es. nome@esempio.it)'
    case 'addressLine':
      if (!valore) return "L'indirizzo è obbligatorio"
      if (valore.length < 5 || valore.length > 120) return "L'indirizzo ha da 5 a 120 caratteri"
      return INDIRIZZO.test(valore) ? null : 'Indica via e numero civico (oppure snc)'
    case 'postalCode':
      if (!valore) return 'Il CAP è obbligatorio'
      return CAP.test(valore) ? null : 'Il CAP è di 5 cifre'
    case 'city':
      if (!valore) return 'La città è obbligatoria'
      if (valore.length < 2 || valore.length > 60) return 'La città ha da 2 a 60 caratteri'
      return NOME.test(valore) ? null : 'La città contiene caratteri non ammessi'
    case 'province':
      if (!valore) return 'La provincia è obbligatoria'
      // Elenco non caricato (server lento o demo): resta il controllo sul formato, il server decide
      if (sigle.size === 0) return /^[A-Z]{2}$/.test(valore) ? null : 'La provincia è una sigla di 2 lettere'
      return sigle.has(valore) ? null : 'Sigla di provincia non valida'
    default:
      return null
  }
}

// Cliente con gli spazi esterni tolti: è la versione che si controlla e si invia
export function ripulisci(c: DatiCliente): DatiCliente {
  return {
    ...c,
    firstName: c.firstName.trim(),
    lastName: c.lastName.trim(),
    email: c.email.trim().toLowerCase(),
    addressLine: c.addressLine.trim(),
    postalCode: c.postalCode.trim(),
    city: c.city.trim(),
    province: c.province.trim().toUpperCase(),
  }
}

// Errore di un solo campo, con la chiave usata dal server ("customer.postalCode")
export function erroreCampo(campo: CampoCliente, c: DatiCliente, sigle: ReadonlySet<string>): string | null {
  const valore = ripulisci(c)[campo]
  return typeof valore === 'string' ? errore(campo, valore, sigle) : null
}

// Tutti gli errori del cliente; vuoto se si può inviare
export function validaCliente(c: DatiCliente, sigle: ReadonlySet<string>): Record<string, string> {
  const pulito = ripulisci(c)
  const errori: Record<string, string> = {}
  const campi: CampoCliente[] = ['firstName', 'lastName', 'email', 'addressLine', 'postalCode', 'city', 'province']
  for (const campo of campi) {
    const messaggio = errore(campo, pulito[campo] as string, sigle)
    if (messaggio) errori[`customer.${campo}`] = messaggio
  }
  if (!pulito.privacyConsent) errori['customer.privacyConsent'] = 'Serve il consenso privacy'
  return errori
}
