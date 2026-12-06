package io.github.auticad.retail.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Parità con Python: il file di prova contiene ingressi, scala e riferimento calcolati da feature.costruisci;
 * la versione Java deve dare gli stessi numeri.
 */
class FeatureBuilderTest {

    @Test
    void gliIngressiCoincidonoConQuelliCalcolatiDaPython() throws IOException {
        JsonNode root;
        try (InputStream in = getClass().getResourceAsStream("/forecast/parita-feature.json")) {
            root = JsonMapper.builder().build().readTree(in);
        }
        LocalDate end = LocalDate.parse(root.path("end").asString());
        List<String> columns = new ArrayList<>();
        root.path("columns").forEach(n -> columns.add(n.asString()));
        Map<Integer, DailySeries> series = new HashMap<>();
        root.path("series").properties().forEach(e -> {
            Map<LocalDate, Double> values = new HashMap<>();
            e.getValue().forEach(p -> values.put(LocalDate.parse(p.path(0).asString()), p.path(1).asDouble()));
            LocalDate first = values.keySet().stream().min(LocalDate::compareTo).orElseThrow();
            series.put(Integer.parseInt(e.getKey()), new DailySeries(first, end, values));
        });

        int compared = 0;
        for (JsonNode c : root.path("cases")) {
            LocalDate date = LocalDate.parse(c.path("date").asString());
            String label = "negozio " + c.path("store").asInt() + ", " + date + ", h" + c.path("horizon").asInt();
            Optional<FeatureBuilder.History> built = FeatureBuilder.history(
                    series.get(c.path("store").asInt()), date, c.path("horizon").asInt());
            assertThat(built.isPresent()).as(label).isEqualTo(c.path("present").asBoolean());
            if (built.isEmpty()) {
                continue;
            }
            JsonNode w = c.path("weather");
            DailyWeather weather = new DailyWeather(w.path(0).asDouble(), w.path(1).asDouble(), w.path(2).asDouble(),
                    w.path(3).asString(), "SINTETICO");
            double[] x = FeatureBuilder.vector(built.get(), date, weather, columns);
            assertThat(built.get().scale()).as(label).isCloseTo(c.path("scale").asDouble(), within(1e-6));
            assertThat(built.get().reference()).as(label).isCloseTo(c.path("reference").asDouble(), within(1e-6));
            for (int i = 0; i < x.length; i++) {
                assertThat(x[i]).as(label + ", " + columns.get(i)).isCloseTo(c.path("x").path(i).asDouble(), within(1e-9));
            }
            compared++;
        }
        assertThat(compared).isGreaterThan(40);
    }

    @Test
    void unAnnoPrimaAZeroNonAzzeraIlRiferimentoELaFestaRestaChiusa() {
        LocalDate end = LocalDate.of(2026, 12, 3);
        Map<LocalDate, Double> values = new HashMap<>();
        LocalDate.of(2025, 10, 1).datesUntil(end.plusDays(1)).forEach(d -> values.put(d, 100.0));
        values.remove(LocalDate.of(2025, 12, 25));
        DailySeries series = new DailySeries(LocalDate.of(2025, 10, 1), end, values);
        // 24/12/2026: 364 giorni prima c'è il 25/12/2025, chiuso
        FeatureBuilder.History eve = FeatureBuilder.history(series, LocalDate.of(2026, 12, 24), 28).orElseThrow();
        assertThat(eve.reference()).isEqualTo(100.0);
        assertThat(eve.closed()).isFalse();
        assertThat(eve.irregular()).isTrue();
        FeatureBuilder.History christmas = FeatureBuilder.history(series, LocalDate.of(2026, 12, 25), 28).orElseThrow();
        assertThat(christmas.closed()).isTrue();
        assertThat(christmas.reference()).isZero();
        assertThat(HolidayCalendar.sameFeastYearBefore(LocalDate.of(2027, 3, 28))).contains(LocalDate.of(2026, 4, 5));
    }

    @Test
    void festivitaComeNelCalendarioPython() {
        assertThat(HolidayCalendar.easter(2026)).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(HolidayCalendar.isHoliday(LocalDate.of(2026, 4, 6))).isTrue();   // lunedì dell'Angelo
        assertThat(HolidayCalendar.isHoliday(LocalDate.of(2026, 12, 8))).isTrue();
        assertThat(HolidayCalendar.variables(LocalDate.of(2026, 12, 7))).containsEntry("vigilia", 1.0)
                .containsEntry("wd0", 1.0).containsEntry("festivo", 0.0);
    }

    @Test
    void orizzonteIlPiuPiccoloCheCopreLaDistanza() {
        assertThat(List.of(Horizons.per(1), Horizons.per(7), Horizons.per(8), Horizons.per(16), Horizons.per(17),
                Horizons.per(28))).containsExactly(7, 7, 16, 16, 28, 28);
    }
}
