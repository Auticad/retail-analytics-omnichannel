package io.github.auticad.retail.forecast;

/** I tre orizzonti dei modelli (giorni di anticipo), gli stessi di ml/previsioni/previsioni/config.py. */
final class Horizons {

    static final int MASSIMO = 28;

    private Horizons() {
    }

    /** Il più piccolo orizzonte che copre un giorno distante {@code distanza} giorni dall'ultimo giorno completo. */
    static int per(long distanza) {
        if (distanza < 1 || distanza > MASSIMO) {
            throw new IllegalArgumentException("Distanza fuori dagli orizzonti dei modelli: " + distanza);
        }
        return distanza <= 7 ? 7 : distanza <= 16 ? 16 : 28;
    }
}
