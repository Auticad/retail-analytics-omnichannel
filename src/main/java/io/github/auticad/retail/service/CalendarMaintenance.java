package io.github.auticad.retail.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * All'avvio controlla che il calendario dim_date copra almeno i prossimi 12 mesi e, se serve, lo estende
 * fino al 31 dicembre dell'anno necessario. Senza calendario le vendite nuove sparirebbero dalle viste
 * di Power BI, che fanno join sulla data.
 */
@Component
@Order(1)
public class CalendarMaintenance implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CalendarMaintenance.class);
    private static final Locale ITALIAN = Locale.ITALIAN;

    private final JdbcTemplate jdbc;

    public CalendarMaintenance(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        extendTo(LocalDate.now().plusMonths(12));
    }

    /** Estende il calendario fino al 31/12 dell'anno di "needed". Restituisce i giorni aggiunti. */
    public int extendTo(LocalDate needed) {
        LocalDate last = jdbc.queryForObject("SELECT MAX(date_value) FROM dim_date", LocalDate.class);
        if (last != null && !last.isBefore(needed)) {
            return 0;
        }
        LocalDate from = last == null ? LocalDate.of(needed.getYear(), 1, 1) : last.plusDays(1);
        LocalDate to = LocalDate.of(needed.getYear(), 12, 31);
        List<Object[]> rows = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            rows.add(new Object[] {
                    d.getYear() * 10_000 + d.getMonthValue() * 100 + d.getDayOfMonth(),
                    d, d.getYear(), (d.getMonthValue() - 1) / 3 + 1, d.getMonthValue(),
                    capitalize(d.getMonth().getDisplayName(TextStyle.FULL, ITALIAN)),
                    String.format("%d-%02d", d.getYear(), d.getMonthValue()),
                    d.withDayOfMonth(1),
                    d.getDayOfWeek().getValue(),
                    capitalize(d.getDayOfWeek().getDisplayName(TextStyle.FULL, ITALIAN)),
                    d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY ? 1 : 0});
        }
        jdbc.batchUpdate("""
                INSERT INTO dim_date (date_key, date_value, year_number, quarter_number, month_number, month_name,
                                      month_label, month_start, weekday_number, weekday_name, is_weekend)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", rows);
        log.info("Calendario esteso dal {} al {} ({} giorni)", from, to, rows.size());
        return rows.size();
    }

    private static String capitalize(String text) {
        return text.substring(0, 1).toUpperCase(ITALIAN) + text.substring(1);
    }
}
