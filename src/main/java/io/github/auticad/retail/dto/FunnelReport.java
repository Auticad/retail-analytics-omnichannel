package io.github.auticad.retail.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Funnel del negozio online nel periodo: sessioni, prodotti visti, carrelli, checkout, pagamenti, ordini.
 *
 * @param conversionRatePct   ordini / sessioni × 100
 * @param cartAbandonmentPct  (1 − ordini / sessioni con aggiunta al carrello) × 100
 * @param paymentFailurePct   (1 − ordini / pagamenti avviati) × 100: pagamenti rifiutati o abbandonati
 */
public record FunnelReport(LocalDate from, LocalDate to, List<FunnelStep> steps, BigDecimal conversionRatePct,
                           BigDecimal cartAbandonmentPct, BigDecimal paymentFailurePct) {
}
