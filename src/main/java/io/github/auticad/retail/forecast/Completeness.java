package io.github.auticad.retail.forecast;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Ultimo giorno completo, con la regola di completezza.py: in entrambe le misure ogni negozio già aperto ha un valore
 * maggiore di zero. Si controllano gli ultimi 8 giorni di dati.
 */
final class Completeness {

    static final int MASSIMO_GIORNI_SCARTATI = 7;

    private Completeness() {
    }

    static LocalDate lastCompleteDay(Map<Measure, Map<Long, DailySeries>> series, Map<Long, String> storeCodes) {
        LocalDate end = series.values().stream()
                .flatMap(m -> m.values().stream())
                .flatMap(s -> s.values().keySet().stream())
                .max(LocalDate::compareTo)
                .orElseThrow(() -> new IllegalStateException("Nessun dato di vendite o ingressi: niente da prevedere"));
        for (int skipped = 0; skipped <= MASSIMO_GIORNI_SCARTATI; skipped++) {
            LocalDate day = end.minusDays(skipped);
            if (missing(series, storeCodes, day).isEmpty()) {
                return day;
            }
        }
        throw new IllegalStateException("Nessun giorno completo negli ultimi " + (MASSIMO_GIORNI_SCARTATI + 1)
                + " giorni fino al " + end + " (mancano: " + String.join(", ", missing(series, storeCodes, end)) + ")");
    }

    private static List<String> missing(Map<Measure, Map<Long, DailySeries>> series, Map<Long, String> storeCodes,
                                        LocalDate day) {
        List<String> out = new ArrayList<>();
        series.forEach((measure, byStore) -> byStore.forEach((store, s) -> {
            if (s.first() != null && !s.first().isAfter(day) && !(s.values().getOrDefault(day, 0.0) > 0)) {
                out.add(measure.chiave() + " " + storeCodes.getOrDefault(store, String.valueOf(store)));
            }
        }));
        out.sort(String::compareTo);
        return out;
    }
}
