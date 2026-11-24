package io.github.auticad.retail.dto;

import java.math.BigDecimal;

/**
 * Attività di un'ora del giorno (0-23) nel periodo.
 *
 * @param visitors          ingressi in negozio dell'ora; zero per il canale ONLINE, che non ha sessioni orarie
 * @param conversionRatePct scontrini del canale negozio / ingressi × 100; zero per il canale ONLINE
 */
public record HourlyKpi(int hour, long transactions, BigDecimal revenue, long visitors,
                        BigDecimal conversionRatePct) {
}
