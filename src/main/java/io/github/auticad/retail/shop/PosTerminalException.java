package io.github.auticad.retail.shop;

/**
 * La richiesta di pagamento non è arrivata a buon fine sul terminale (fase 12). {@link Kind} decide la risposta
 * alla cassa: 503 con codice TERMINAL_UNREACHABLE, 409 se il terminale è occupato, 502 se lo rifiuta.
 */
public class PosTerminalException extends RuntimeException {

    public enum Kind {
        /** Nessuna risposta (container fermo, rete, timeout) o errore del terminale: nessuna vendita. */
        UNREACHABLE("TERMINAL_UNREACHABLE"),
        /** Il terminale ha già un pagamento in corso. */
        BUSY("TERMINAL_BUSY"),
        /** Il terminale risponde ma rifiuta il messaggio: segreto diverso, formato, richiesta già scaduta. */
        REFUSED("TERMINAL_REFUSED");

        private final String code;

        Kind(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    private final Kind kind;

    public PosTerminalException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
