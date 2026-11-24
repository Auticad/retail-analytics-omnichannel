package io.github.auticad.retail.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * KPI di un canale (o del totale) nel periodo, scomposti secondo la formula del retail:
 * <pre>
 *   Fatturato     = Visitatori × Conversione × Scontrino medio
 *   Scontrino medio = UPT × Prezzo medio unitario
 * </pre>
 * I visitatori sono gli ingressi in negozio per il canale STORE e le sessioni per il canale ONLINE.
 *
 * @param channel             STORE, ONLINE oppure ALL per il totale
 * @param conversionRatePct   scontrini / visitatori × 100, due decimali
 * @param averageTicket       fatturato / scontrini
 * @param unitsPerTransaction pezzi / scontrini (UPT)
 * @param averageUnitPrice    fatturato / pezzi
 * @param revenueSharePct     quota del fatturato di tutti i canali, un decimale
 */
public record ChannelKpi(String channel, String label, BigDecimal revenue, long transactions, long units,
                         long visitors, BigDecimal conversionRatePct, BigDecimal averageTicket,
                         BigDecimal unitsPerTransaction, BigDecimal averageUnitPrice, BigDecimal revenueSharePct) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** Calcola i rapporti dai totali; ogni divisione per zero restituisce zero. */
    public static ChannelKpi of(String channel, String label, BigDecimal revenue, long transactions, long units,
                                long visitors, BigDecimal allChannelsRevenue) {
        return new ChannelKpi(channel, label, revenue, transactions, units, visitors,
                ratio(BigDecimal.valueOf(transactions).multiply(HUNDRED), visitors, 2),
                ratio(revenue, transactions, 2),
                ratio(BigDecimal.valueOf(units), transactions, 2),
                ratio(revenue, units, 2),
                allChannelsRevenue.signum() == 0 ? BigDecimal.ZERO
                        : revenue.multiply(HUNDRED).divide(allChannelsRevenue, 1, RoundingMode.HALF_UP));
    }

    private static BigDecimal ratio(BigDecimal numerator, long denominator, int scale) {
        return denominator == 0 ? BigDecimal.ZERO
                : numerator.divide(BigDecimal.valueOf(denominator), scale, RoundingMode.HALF_UP);
    }
}
