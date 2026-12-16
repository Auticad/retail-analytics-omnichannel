package io.github.auticad.retail.assistant;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Component;

/**
 * Tetto giornaliero alle richieste al modello (domande e commenti insieme). È una seconda difesa, dopo il
 * limite di spesa mensile impostato nella console del fornitore (OpenAI o Anthropic): un errore in un workflow o un ciclo di prove
 * non può consumare più di retail.assistant.max-calls-per-day chiamate al giorno.
 * Il conteggio vive in memoria e riparte a mezzanotte (fuso di Roma) o al riavvio dell'applicazione.
 */
@Component
public class AiBudget {

    private final int massimo;
    private final Clock clock;

    private LocalDate giorno;
    private int usate;

    public AiBudget(AssistantProperties properties, Clock clock) {
        this.massimo = properties.maxCallsPerDay();
        this.clock = clock;
    }

    /** Conta una richiesta; oltre il tetto lancia AssistantUnavailableException e la richiesta non parte. */
    public synchronized void consuma() {
        LocalDate oggi = LocalDate.now(clock);
        if (!oggi.equals(giorno)) {
            giorno = oggi;
            usate = 0;
        }
        if (usate >= massimo) {
            throw new AssistantUnavailableException("Raggiunto il limite di " + massimo
                    + " richieste al modello per oggi (retail.assistant.max-calls-per-day)");
        }
        usate++;
    }

    public synchronized int usateOggi() {
        return LocalDate.now(clock).equals(giorno) ? usate : 0;
    }
}
