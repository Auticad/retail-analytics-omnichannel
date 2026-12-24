package io.github.auticad.retail.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Testo fisso del blocco serale: stesse cifre della pagina, nessun modello, sempre entro la didascalia di Telegram. */
class EveningBlockTextTest {

    static final LocalDate GIORNO = EveningBlockDati.GIORNO;

    @Test
    void scriveLeTreSezioniConDateENumeri() {
        assertThat(EveningBlockText.testo(EveningBlockDati.completi())).isEqualTo("""
                Previsioni (calcolo del 23/12)
                Vendite previste nei negozi dal 24/12 al 30/12: 28.000 €, ingressi 3.500.
                Online nello stesso periodo: 12.345 €.
                Scostamenti del 23/12 oltre soglia: 2 su 24 confronti (vendite oltre il 25%: 1, ingressi oltre il 20%: 1).

                Magazzino e resi
                Giacenza del 21/12: 45.678 pezzi, 1.234.567 € al costo.
                Resi degli ultimi 28 giorni (26/11 - 23/12): 321 pezzi, 12.346 €.

                Assortimento e saldi (fotografia del 24/12)
                Riordini proposti: 45, di cui 12 a priorità alta.
                Sconti proposti: 30, capitale fermo 123.456 €.
                Negozi sotto il margine di stagione: 3 su 12.""");
    }

    @Test
    void ognicSezioneSenzaDatiLoDice() {
        String testo = EveningBlockText.testo(EveningBlockDati.vuoti());

        assertThat(testo)
                .contains("Previsioni\nNessuna previsione calcolata.")
                .contains("Giacenza non disponibile.")
                .contains("Resi degli ultimi 28 giorni (26/11 - 23/12): 0 pezzi, 0 €.")
                .contains("Assortimento e saldi\nFotografia non disponibile.");
    }

    @Test
    void segnalaUnCalcoloNonAggiornatoEUnaFinestraIncompleta() {
        EveningBlock.Previsioni vecchie = new EveningBlock.Previsioni(GIORNO.minusDays(3), GIORNO.plusDays(1),
                GIORNO.plusDays(7), List.of(new EveningBlock.VenditeGiorno(GIORNO.plusDays(1), BigDecimal.TEN)),
                BigDecimal.TEN, 5, null, 0, 0, 0);
        EveningBlock dati = new EveningBlock(GIORNO, vecchie, null, EveningBlockDati.vuoti().resi(), null,
                LocalDateTime.of(2026, 12, 24, 19, 30));

        String testo = EveningBlockText.testo(dati);

        assertThat(testo)
                .contains("Previsioni (calcolo del 20/12, non aggiornato ai dati del 23/12)")
                .contains("(1 giorno su 7)")
                .contains("Scostamenti del 23/12: nessun confronto disponibile.")
                .doesNotContain("Online");
    }

    @Test
    void nessunGiornoPrevistoNellaFinestra() {
        EveningBlock.Previsioni senzaRighe = new EveningBlock.Previsioni(GIORNO.minusDays(40), GIORNO.plusDays(1),
                GIORNO.plusDays(7), List.of(), BigDecimal.ZERO, 0, null, 0, 0, 0);
        EveningBlock dati = new EveningBlock(GIORNO, senzaRighe, null, EveningBlockDati.vuoti().resi(), null,
                LocalDateTime.of(2026, 12, 24, 19, 30));

        assertThat(EveningBlockText.testo(dati))
                .contains("Nessuna previsione dal 24/12 al 30/12.")
                .doesNotContain("Vendite previste");
    }

    @Test
    void conNumeriGrandiRestaNellaDidascaliaDiTelegram() {
        EveningBlock dati = new EveningBlock(GIORNO,
                EveningBlockDati.previsioni(GIORNO.minusDays(3), new BigDecimal("999999999.00"), 9999, 4999, 4999),
                new EveningBlock.Giacenza(GIORNO, 999_999_999L, new BigDecimal("999999999999.00")),
                new EveningBlock.Resi(GIORNO.minusDays(27), GIORNO, 999_999_999L, new BigDecimal("999999999999.00")),
                new EveningBlock.Assortimento(GIORNO, 999_999, 999_999, 999_999, new BigDecimal("999999999999.00"),
                        999, 999),
                LocalDateTime.of(2026, 12, 24, 19, 30));

        assertThat(EveningBlockText.testo(dati).length()).isLessThanOrEqualTo(1024);
    }
}
