package io.github.auticad.retail.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.SplittableRandom;

import org.junit.jupiter.api.Test;

/**
 * Criterio di accettazione della fase 5: scontrino medio = UPT × prezzo medio unitario.
 * È un'identità aritmetica (fatturato/scontrini = pezzi/scontrini × fatturato/pezzi): il test controlla
 * che il codice la rispetti dopo gli arrotondamenti a due decimali, insieme alla formula completa
 * fatturato = visitatori × conversione × scontrino medio.
 */
class ChannelKpiTest {

    @Test
    void iRapportiDiUnNegozioTipico() {
        // ordine di grandezza dei dati generati: scontrino intorno a 51 €, 2,1 pezzi, conversione 25%
        ChannelKpi kpi = ChannelKpi.of("STORE", "Negozio", new BigDecimal("4630881.47"), 90_421, 190_318,
                352_905, new BigDecimal("5190000.00"));

        assertThat(kpi.averageTicket()).isEqualByComparingTo("51.21");
        assertThat(kpi.unitsPerTransaction()).isEqualByComparingTo("2.10");
        assertThat(kpi.averageUnitPrice()).isEqualByComparingTo("24.33");
        assertThat(kpi.conversionRatePct()).isEqualByComparingTo("25.62");
        assertThat(kpi.revenueSharePct()).isEqualByComparingTo("89.2");
    }

    @Test
    void scontrinoMedioUgualeUptPerPrezzoMedioUnitario() {
        // 10.000 combinazioni casuali ma ripetibili (seme fisso), dal negozio piccolo all'intera rete
        SplittableRandom random = new SplittableRandom(20250101);
        for (int i = 0; i < 10_000; i++) {
            long transactions = random.nextLong(50, 2_000_000);
            long units = Math.round(transactions * (1.0 + 2.5 * random.nextDouble()));
            BigDecimal revenue = BigDecimal.valueOf(units * (5.0 + 120.0 * random.nextDouble()))
                    .setScale(2, RoundingMode.HALF_UP);
            long visitors = Math.round(transactions / (0.015 + 0.33 * random.nextDouble()));

            ChannelKpi kpi = ChannelKpi.of("STORE", "Negozio", revenue, transactions, units, visitors, revenue);

            BigDecimal upt = kpi.unitsPerTransaction();
            BigDecimal price = kpi.averageUnitPrice();
            BigDecimal ticket = kpi.averageTicket();
            // UPT, prezzo medio e scontrino sono arrotondati al centesimo: ognuno può spostarsi di 0,005.
            // Lo scarto fra scontrino e UPT × prezzo resta quindi entro 0,005 × (UPT + prezzo) + 0,01.
            BigDecimal gap = ticket.subtract(upt.multiply(price)).abs();
            BigDecimal bound = upt.add(price).multiply(new BigDecimal("0.005")).add(new BigDecimal("0.01"));
            assertThat(gap)
                    .as("scontrino %s, UPT %s, prezzo medio %s", ticket, upt, price)
                    .isLessThanOrEqualTo(bound);
            // Fatturato = visitatori × conversione × scontrino medio (conversione in percentuale, due decimali):
            // ricostruito dai fattori arrotondati, resta entro lo 0,5% del fatturato vero
            BigDecimal rebuilt = BigDecimal.valueOf(visitors).multiply(kpi.conversionRatePct())
                    .multiply(ticket).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            assertThat(relativeGap(revenue, rebuilt)).isBetween(0.0, 0.005);
        }
    }

    @Test
    void senzaScontriniNessunaDivisionePerZero() {
        ChannelKpi kpi = ChannelKpi.of("ONLINE", "Online", BigDecimal.ZERO, 0, 0, 0, BigDecimal.ZERO);

        assertThat(kpi.averageTicket()).isEqualByComparingTo("0");
        assertThat(kpi.unitsPerTransaction()).isEqualByComparingTo("0");
        assertThat(kpi.averageUnitPrice()).isEqualByComparingTo("0");
        assertThat(kpi.conversionRatePct()).isEqualByComparingTo("0");
        assertThat(kpi.revenueSharePct()).isEqualByComparingTo("0");
    }

    private static double relativeGap(BigDecimal expected, BigDecimal actual) {
        return expected.subtract(actual).abs().divide(expected, 10, RoundingMode.HALF_UP).doubleValue();
    }
}
