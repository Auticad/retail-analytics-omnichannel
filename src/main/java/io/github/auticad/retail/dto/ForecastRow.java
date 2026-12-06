package io.github.auticad.retail.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Fase 13: previsione di un negozio per un giorno. {@code forecast} viene dal modello o dal riferimento
 * stagionale ({@code forecastSource}); {@code actual} e gli scostamenti ci sono solo per i giorni completi.
 * I campi che possono mancare sono null: modelValue, modelVariant, weatherSource, actual, deviation, deviationPercent.
 */
public record ForecastRow(
        String storeCode,
        String storeName,
        LocalDate date,
        String measure,
        BigDecimal forecast,
        String forecastSource,
        BigDecimal referenceValue,
        BigDecimal modelValue,
        String modelVariant,
        int horizonDays,
        LocalDate originDate,
        String runType,
        String weatherSource,
        BigDecimal actual,
        BigDecimal deviation,
        BigDecimal deviationPercent) {
}
