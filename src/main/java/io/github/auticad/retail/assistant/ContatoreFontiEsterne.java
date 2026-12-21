package io.github.auticad.retail.assistant;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Component;

/**
 * Contatore unico delle richieste HTTP reali ai siti esterni (fase 15): al massimo
 * retail.assistant.fonti-esterne.max-chiamate-al-giorno al giorno. Come {@link AiBudget} vive in memoria e riparte
 * a mezzanotte (fuso di Roma) o al riavvio dell'applicazione: è una scelta del 21/12/2026 (app didattica, niente
 * persistenza in più). Conta ogni richiesta partita, anche se poi fallisce; una risposta dalla cache non passa di qui.
 */
@Component
public class ContatoreFontiEsterne {

    private final int massimo;
    private final Clock clock;

    private LocalDate giorno;
    private int usate;

    public ContatoreFontiEsterne(FontiEsterneProperties properties, Clock clock) {
        this.massimo = properties.maxChiamateAlGiorno();
        this.clock = clock;
    }

    /** Conta una richiesta; oltre il tetto lancia FonteEsternaException e la richiesta non parte. */
    public synchronized void consuma() {
        LocalDate oggi = LocalDate.now(clock);
        if (!oggi.equals(giorno)) {
            giorno = oggi;
            usate = 0;
        }
        if (usate >= massimo) {
            throw new FonteEsternaException("Raggiunto il limite di " + massimo
                    + " richieste ai siti esterni per oggi: riprova domani");
        }
        usate++;
    }

    public synchronized int usateOggi() {
        return LocalDate.now(clock).equals(giorno) ? usate : 0;
    }
}
