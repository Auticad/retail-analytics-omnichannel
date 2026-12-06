package io.github.auticad.retail.forecast;

import java.time.LocalDate;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * Serie giornaliera di un negozio, con le regole di feature.serie_larga: nessun valore prima del primo giorno con
 * dati del negozio e dopo l'ultimo giorno utilizzabile; zero per i giorni senza righe in mezzo.
 */
record DailySeries(LocalDate first, LocalDate end, Map<LocalDate, Double> values) {

    OptionalDouble at(LocalDate date) {
        if (first == null || date.isBefore(first) || date.isAfter(end)) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(values.getOrDefault(date, 0.0));
    }

    /** La stessa serie fermata a una data precedente. */
    DailySeries until(LocalDate newEnd) {
        return new DailySeries(first, newEnd.isBefore(end) ? newEnd : end, values);
    }
}
