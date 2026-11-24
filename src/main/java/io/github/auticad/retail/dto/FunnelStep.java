package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Un passo del funnel online.
 *
 * @param rateFromPreviousPct quota del passo precedente che arriva a questo passo (un decimale)
 * @param rateFromFirstPct    quota delle sessioni che arriva a questo passo (due decimali)
 */
public record FunnelStep(String step, String label, long count, BigDecimal rateFromPreviousPct,
                         BigDecimal rateFromFirstPct) {
}
