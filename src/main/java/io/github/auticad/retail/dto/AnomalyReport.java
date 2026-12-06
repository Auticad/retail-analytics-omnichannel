package io.github.auticad.retail.dto;

import java.time.LocalDate;
import java.util.List;

/** Fase 13: giorni in cui il consuntivo si allontana dal previsto più della soglia (in percentuale del previsto). */
public record AnomalyReport(
        LocalDate from,
        LocalDate to,
        int thresholdPercent,
        int comparedRows,
        List<ForecastRow> rows) {
}
