package io.github.auticad.retail.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;

/** Dati di prova del blocco serale, condivisi dai test del testo e dell'immagine. */
final class EveningBlockDati {

    static final LocalDate GIORNO = LocalDate.of(2026, 12, 23);

    private EveningBlockDati() {
    }

    static EveningBlock completi() {
        return new EveningBlock(GIORNO, previsioni(GIORNO, new BigDecimal("12345.00"), 24, 1, 1),
                new EveningBlock.Giacenza(LocalDate.of(2026, 12, 21), 45678, new BigDecimal("1234567.40")),
                new EveningBlock.Resi(LocalDate.of(2026, 11, 26), GIORNO, 321, new BigDecimal("12345.60")),
                new EveningBlock.Assortimento(LocalDate.of(2026, 12, 24), 45, 12, 30, new BigDecimal("123456.00"), 3, 12),
                LocalDateTime.of(2026, 12, 24, 19, 30));
    }

    /** Sette giorni di previsione da 1.000 euro in più ciascuno: 1.000 + 2.000 + ... + 7.000 = 28.000. */
    static EveningBlock.Previsioni previsioni(LocalDate calcolo, BigDecimal online, int confronti, int oltreVendite,
                                              int oltreIngressi) {
        List<EveningBlock.VenditeGiorno> giorni = IntStream.rangeClosed(1, 7)
                .mapToObj(i -> new EveningBlock.VenditeGiorno(GIORNO.plusDays(i), BigDecimal.valueOf(i * 1000L)))
                .toList();
        return new EveningBlock.Previsioni(calcolo, GIORNO.plusDays(1), GIORNO.plusDays(7), giorni,
                new BigDecimal("28000.00"), 3500, online, confronti, oltreVendite, oltreIngressi);
    }

    static EveningBlock vuoti() {
        return new EveningBlock(GIORNO, null, null,
                new EveningBlock.Resi(LocalDate.of(2026, 11, 26), GIORNO, 0, BigDecimal.ZERO), null,
                LocalDateTime.of(2026, 12, 24, 19, 30));
    }
}
