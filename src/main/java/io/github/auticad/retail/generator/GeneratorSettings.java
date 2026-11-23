package io.github.auticad.retail.generator;

import java.time.LocalDate;

/**
 * Parametri del generatore dei dati di esempio.
 *
 * @param seed      seme del generatore pseudo-casuale: stesso seme, stessi dati
 * @param startDate primo giorno di vendite generate
 * @param endDate   ultimo giorno di vendite generate (di norma ieri)
 * @param scale     fattore sui volumi: 1.0 = rete completa, 0.05 = test veloci
 */
public record GeneratorSettings(long seed, LocalDate startDate, LocalDate endDate, double scale) {

    public GeneratorSettings {
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate precede startDate");
        }
        if (scale <= 0) {
            throw new IllegalArgumentException("scale deve essere positivo");
        }
    }
}
