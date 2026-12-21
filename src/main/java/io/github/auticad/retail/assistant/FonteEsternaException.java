package io.github.auticad.retail.assistant;

/**
 * Una richiesta a un sito esterno non è andata a buon fine o non è ammessa: sito fuori elenco, limite giornaliero
 * raggiunto, timeout, risposta inattesa. Il messaggio è scritto per il modello e per l'utente: nessun indirizzo
 * completo, nessun contenuto della risposta esterna.
 */
public class FonteEsternaException extends RuntimeException {

    public FonteEsternaException(String message) {
        super(message);
    }

    public FonteEsternaException(String message, Throwable cause) {
        super(message, cause);
    }
}
