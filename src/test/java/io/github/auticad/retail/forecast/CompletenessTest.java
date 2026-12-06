package io.github.auticad.retail.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class CompletenessTest {

    private static final LocalDate END = LocalDate.of(2026, 12, 5);
    private static final Map<Long, String> CODES = Map.of(1L, "MI01", 2L, "MI02");

    private static DailySeries series(int lastDaysMissing) {
        Map<LocalDate, Double> values = new HashMap<>();
        for (int i = lastDaysMissing; i < 40; i++) {
            values.put(END.minusDays(i), 10.0);
        }
        return new DailySeries(END.minusDays(39), END, values);
    }

    @Test
    void ilGiornoParzialeInCodaSiEsclude() {
        // il 5/12 un solo negozio ha vendite (cassa), gli ingressi si fermano al 4/12
        Map<Measure, Map<Long, DailySeries>> data = Map.of(
                Measure.VENDITE, Map.of(1L, series(0), 2L, series(1)),
                Measure.INGRESSI, Map.of(1L, series(1), 2L, series(1)));
        assertThat(Completeness.lastCompleteDay(data, CODES)).isEqualTo(END.minusDays(1));
    }

    @Test
    void oltreUnaSettimanaIncompletaCiSiFerma() {
        Map<Measure, Map<Long, DailySeries>> data = Map.of(
                Measure.VENDITE, Map.of(1L, series(0), 2L, series(9)));
        assertThatThrownBy(() -> Completeness.lastCompleteDay(data, CODES))
                .hasMessageContaining("mancano: vendite MI02");
    }
}
