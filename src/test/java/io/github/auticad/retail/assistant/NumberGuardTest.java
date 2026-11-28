package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** Il controllo che decide se un commento del modello si può inviare. */
class NumberGuardTest {

    final DailyFacts fatti = FattiDiProva.giovedi();

    @Test
    void accettaINumeriDeiFattiScrittiAllItaliana() {
        String testo = "Giovedì 26/11/2026 la rete ha fatturato 48.210,35 euro, +7,1 % rispetto al 19/11/2026. "
                + "L'online pesa il 12,7 % con una conversione del 2,05 %. Milano Duomo (MI01) è primo con 6.420,80 euro.";

        assertThat(NumberGuard.numeriNonPresenti(testo, fatti)).isEmpty();
    }

    @Test
    void accettaINumeriArrotondati() {
        String testo = "Fatturato di circa 48.210 euro con un margine del 41 % e 2.154 pezzi venduti.";

        assertThat(NumberGuard.numeriNonPresenti(testo, fatti)).isEmpty();
    }

    @Test
    void segnalaUnImportoInventato() {
        String testo = "La rete ha fatturato 49.000,00 euro.";

        assertThat(NumberGuard.numeriNonPresenti(testo, fatti)).containsExactly("49.000,00");
    }

    @Test
    void segnalaUnaPercentualeRicalcolataDalModello() {
        // 87,3 % = quota dei negozi fisici: è un calcolo del modello, non un dato
        String testo = "I negozi fisici valgono l'87,3 % del fatturato.";

        assertThat(NumberGuard.numeriNonPresenti(testo, fatti)).containsExactly("87,3");
    }

    @Test
    void unCaloSiPuoScrivereSenzaSegno() {
        DailyFacts inCalo = FattiDiProva.conVariazione(new BigDecimal("-4.2"), new BigDecimal("50324.00"));

        assertThat(NumberGuard.numeriNonPresenti("Calo del 4,2 % rispetto a giovedì scorso.", inCalo)).isEmpty();
    }

    @Test
    void leCifreNeiNomiNonContano() {
        String testo = "Il prodotto più venduto è Zaino urbano 25 L; ultimo Lecco Centro (LC01) con 1.980,40 euro.";

        assertThat(NumberGuard.numeriNonPresenti(testo, fatti)).isEmpty();
    }

    @Test
    void piccoliConteggiEDateSonoAmmessi() {
        assertThat(NumberGuard.numeriNonPresenti("Dei 12 negozi, 3 sono sopra la media del 26/11.", fatti)).isEmpty();
        assertThat(NumberGuard.numeriNonPresenti("Dei 15 negozi...", fatti)).containsExactly("15");
    }

    @Test
    void leggeIFormatiPiuComuni() {
        assertThat(NumberGuard.valore("12.345,67")).isEqualByComparingTo("12345.67");
        assertThat(NumberGuard.valore("1.234")).isEqualByComparingTo("1234");
        assertThat(NumberGuard.valore("12.5")).isEqualByComparingTo("12.5");
        assertThat(NumberGuard.valore("45,10")).isEqualByComparingTo("45.1");
        assertThat(NumberGuard.valore("7")).isEqualByComparingTo("7");
    }
}
