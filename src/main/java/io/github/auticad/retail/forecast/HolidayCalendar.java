package io.github.auticad.retail.forecast;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Variabili di calendario dei modelli: copia fedele di ml/previsioni/previsioni/calendario.py.
 * Se cambia una delle due, cambia anche l'altra (lo controlla FeatureBuilderTest).
 */
final class HolidayCalendar {

    private static final Set<MonthDay> FISSE = Set.of(
            MonthDay.of(1, 1), MonthDay.of(1, 6), MonthDay.of(4, 25), MonthDay.of(5, 1), MonthDay.of(6, 2),
            MonthDay.of(8, 15), MonthDay.of(11, 1), MonthDay.of(12, 8), MonthDay.of(12, 25), MonthDay.of(12, 26));

    private HolidayCalendar() {
    }

    /** Domenica di Pasqua (algoritmo di Gauss per il calendario gregoriano). */
    static LocalDate easter(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        return LocalDate.of(year, (h + l - 7 * m + 114) / 31, (h + l - 7 * m + 114) % 31 + 1);
    }

    static boolean isHoliday(LocalDate date) {
        return FISSE.contains(MonthDay.from(date)) || date.equals(easter(date.getYear()).plusDays(1));
    }

    /** Per Natale, Capodanno e Pasqua (giorni di possibile chiusura): la stessa festa dell'anno prima. */
    static Optional<LocalDate> sameFeastYearBefore(LocalDate date) {
        if (MonthDay.from(date).equals(MonthDay.of(12, 25)) || MonthDay.from(date).equals(MonthDay.of(1, 1))) {
            return Optional.of(date.minusYears(1));
        }
        return date.equals(easter(date.getYear())) ? Optional.of(easter(date.getYear() - 1)) : Optional.empty();
    }

    static Map<String, Double> variables(LocalDate date) {
        Map<String, Double> out = new LinkedHashMap<>();
        DayOfWeek day = date.getDayOfWeek();
        for (int k = 0; k < 7; k++) {
            out.put("wd" + k, day.getValue() - 1 == k ? 1.0 : 0.0);
        }
        double angle = 2 * Math.PI * (date.getMonthValue() - 1) / 12;
        out.put("mese_sin", Math.sin(angle));
        out.put("mese_cos", Math.cos(angle));
        out.put("festivo", isHoliday(date) ? 1.0 : 0.0);
        out.put("vigilia", isHoliday(date.plusDays(1)) ? 1.0 : 0.0);
        return out;
    }
}
