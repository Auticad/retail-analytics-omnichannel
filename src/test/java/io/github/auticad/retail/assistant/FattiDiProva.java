package io.github.auticad.retail.assistant;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Fatti di un giovedì qualunque, usati da più classi di test. */
final class FattiDiProva {

    static final LocalDate GIORNO = LocalDate.of(2026, 11, 26);

    private FattiDiProva() {
    }

    static DailyFacts giovedi() {
        return conVariazione(new BigDecimal("7.1"), new BigDecimal("45020.10"));
    }

    static DailyFacts conVariazione(BigDecimal variazione, BigDecimal fatturatoConfronto) {
        return new DailyFacts(GIORNO, "giovedì",
                new BigDecimal("48210.35"), new BigDecimal("41.3"), 2154, 1012,
                GIORNO.minusWeeks(1), fatturatoConfronto, variazione,
                new BigDecimal("42110.20"), new BigDecimal("18.42"), new BigDecimal("46.30"),
                new BigDecimal("6100.15"), new BigDecimal("12.7"), new BigDecimal("2.05"),
                "Milano Duomo (MI01)", new BigDecimal("6420.80"),
                "Lecco Centro (LC01)", new BigDecimal("1980.40"),
                "Zaino urbano 25 L", new BigDecimal("890.00"));
    }

    static DailyFacts senzaVendite() {
        return new DailyFacts(GIORNO, "giovedì", BigDecimal.ZERO, BigDecimal.ZERO, 0, 0,
                GIORNO.minusWeeks(1), BigDecimal.ZERO, null,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, null, null, null, null, null);
    }
}
