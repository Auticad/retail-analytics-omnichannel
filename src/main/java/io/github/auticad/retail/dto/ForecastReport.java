package io.github.auticad.retail.dto;

import java.time.LocalDate;
import java.util.List;

/** Fase 13: previsioni del periodo, con l'ultimo calcolo operativo (null se non ce n'è ancora uno). */
public record ForecastReport(
        ForecastRunResponse lastRun,
        LocalDate from,
        LocalDate to,
        String attribution,
        List<ForecastRow> rows) {
}
