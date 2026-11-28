package io.github.auticad.retail.assistant;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Esegue una chiamata al modello con un tempo massimo. Una richiesta HTTP non resta appesa per minuti:
 * scaduto il tempo, chi aspetta riceve subito AssistantUnavailableException (503) e il thread virtuale
 * della chiamata viene interrotto.
 */
final class AiCalls {

    /** Un thread virtuale per chiamata: costa pochissimo e non occupa i thread di Tomcat. */
    private static final ExecutorService ESECUTORE = Executors.newVirtualThreadPerTaskExecutor();

    private static final int MAX_DETTAGLIO = 200;

    private AiCalls() {
    }

    static String conTimeout(Supplier<String> chiamata, Duration timeout) {
        Future<String> risultato = ESECUTORE.submit(chiamata::get);
        try {
            return risultato.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            risultato.cancel(true);
            throw new AssistantUnavailableException(
                    "Il modello non ha risposto entro " + timeout.toSeconds() + " secondi", e);
        } catch (ExecutionException e) {
            Throwable causa = e.getCause() != null ? e.getCause() : e;
            if (causa instanceof AssistantUnavailableException indisponibile) {
                throw indisponibile;
            }
            throw new AssistantUnavailableException("Il modello non è raggiungibile: " + dettaglio(causa), causa);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            risultato.cancel(true);
            throw new AssistantUnavailableException("Richiesta al modello interrotta", e);
        }
    }

    /** Messaggio breve per l'utente e per Telegram: classe dell'errore e primi caratteri del testo. */
    private static String dettaglio(Throwable causa) {
        String messaggio = causa.getMessage() == null ? "" : causa.getMessage().replaceAll("\\s+", " ").strip();
        if (messaggio.length() > MAX_DETTAGLIO) {
            messaggio = messaggio.substring(0, MAX_DETTAGLIO) + "...";
        }
        return causa.getClass().getSimpleName() + (messaggio.isEmpty() ? "" : " - " + messaggio);
    }
}
