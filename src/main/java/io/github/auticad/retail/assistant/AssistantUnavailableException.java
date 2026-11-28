package io.github.auticad.retail.assistant;

/**
 * Il modello non può rispondere: chiave mancante, limite giornaliero raggiunto, rete assente, timeout
 * o errore di OpenAI. Le API la traducono in 503; il commento del giorno ripiega sul testo fisso.
 */
public class AssistantUnavailableException extends RuntimeException {

    public AssistantUnavailableException(String message) {
        super(message);
    }

    public AssistantUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
