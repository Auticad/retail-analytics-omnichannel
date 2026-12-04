package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import io.github.auticad.retail.service.MargineStagione.Bilancio;
import io.github.auticad.retail.service.MargineStagione.Voce;
import org.junit.jupiter.api.Test;

/**
 * Fase 12-quater: il margine medio di stagione e il vincolo che lo tiene sopra la soglia, con pochi numeri. Tutti i
 * risultati sono calcolati a mano nel commento del test.
 */
class MargineStagioneTest {

    static BigDecimal d(String s) {
        return new BigDecimal(s);
    }

    static Voce voce(String sku, long pezzi, String costo, Integer sconto, boolean riducibile, boolean liquidazione) {
        return new Voce(sku, pezzi, d(costo), d("100.00"), sconto, riducibile, liquidazione);
    }

    @Test
    void senzaVincoloDaApplicareIlMargineEQuelloDelleVoci() {
        // fatturato 1000 e costo 500; A: 10 pezzi, costo 50, sconto 30 -> prezzo 70. Ricavo 1000 + 700, costo 500 + 500
        Bilancio b = MargineStagione.valuta(d("1000"), d("500"), List.of(voce("A", 10, "50", 30, true, false)), 0,
                true);
        assertThat(b.margine()).isEqualByComparingTo("70.0");
        assertThat(b.margineSenzaVincolo()).isEqualByComparingTo("70.0");
        assertThat(b.margineRealizzato()).isEqualByComparingTo("100.0");
        assertThat(b.riduzioni()).isEmpty();
        assertThat(b.sottoSoglia()).isFalse();
        assertThat(b.pezziInGiacenza()).isEqualTo(10);
        assertThat(b.capitaleResiduo()).isEqualByComparingTo("500.00");
        assertThat(b.ricavoAttesoResiduo()).isEqualByComparingTo("700.00");
        assertThat(b.margineDiManovra()).isEqualByComparingTo("700.00");
    }

    @Test
    void sottoSogliaSiRiduceLoScontoFinoAPortareIlMargineAZero() {
        // fatturato 100, costo 100; A: 10 pezzi, costo 90, sconto 50 -> prezzo 50. Ricavo 100 + 500 contro costo 1000: -40.
        // Ogni scalino da 5 punti vale 50 euro: servono 8 scalini (50 -> 10, prezzo 90, margine 0).
        Bilancio b = MargineStagione.valuta(d("100"), d("100"), List.of(voce("A", 10, "90", 50, true, false)), 0, true);
        assertThat(b.margineSenzaVincolo()).isEqualByComparingTo("-40.0");
        assertThat(b.margine()).isEqualByComparingTo("0.0");
        assertThat(b.sottoSoglia()).isFalse();
        assertThat(b.riduzioni()).hasSize(1);
        assertThat(b.riduzioni().get(0).scontoOriginale()).isEqualTo(50);
        assertThat(b.riduzioni().get(0).scontoNuovo()).isEqualTo(10);
        assertThat(b.riduzioni().get(0).prezzoNuovo()).isEqualByComparingTo("90.00");
        assertThat(b.riduzioni().get(0).margineNuovo()).isEqualByComparingTo("0.0");
        assertThat(b.margineDiManovra()).isEqualByComparingTo("0.00");
    }

    @Test
    void siRiduceDaPrimaLArticoloConIlMargineUnitarioPiuBasso() {
        // A: costo 90, prezzo 50 (-44%); B: costo 40, prezzo 50 (+25%). Ricavo 1000 contro costo 1300: -23,1.
        // Servono 300 euro, 50 per scalino su A: 6 scalini (50 -> 20, prezzo 80). B non si tocca.
        Bilancio b = MargineStagione.valuta(BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(voce("A", 10, "90", 50, true, false), voce("B", 10, "40", 50, true, false)), 0, true);
        assertThat(b.margineSenzaVincolo()).isEqualByComparingTo("-23.1");
        assertThat(b.riduzioni()).hasSize(1);
        assertThat(b.riduzioni().get(0).sku()).isEqualTo("A");
        assertThat(b.riduzioni().get(0).scontoNuovo()).isEqualTo(20);
        assertThat(b.margine()).isEqualByComparingTo("0.0");
    }

    @Test
    void laLiquidazioneNonSiRiduceMaPesaSulMargine() {
        // L: 10 pezzi, costo 50, sconto 70 -> prezzo 30, perdita (50 - 30) * 10 = 200. Ricavo 300 contro costo 500: -40.
        Bilancio b = MargineStagione.valuta(BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(voce("L", 10, "50", 70, false, true)), 0, true);
        assertThat(b.riduzioni()).isEmpty();
        assertThat(b.margine()).isEqualByComparingTo("-40.0");
        assertThat(b.sottoSoglia()).isTrue();
        assertThat(b.perditaLiquidazioni()).isEqualByComparingTo("200.00");
    }

    @Test
    void nonSiScendeSottoLoScontoMinimoEIlBilancioDiceCheSiESottoSoglia() {
        // costo 120 contro listino 100: neanche il 5% rende. 50 -> 5 (9 scalini), prezzo 95, margine -20,8
        Bilancio b = MargineStagione.valuta(BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(voce("A", 10, "120", 50, true, false)), 0, true);
        assertThat(b.riduzioni().get(0).scontoNuovo()).isEqualTo(5);
        assertThat(b.riduzioni().get(0).prezzoNuovo()).isEqualByComparingTo("95.00");
        assertThat(b.margine()).isEqualByComparingTo("-20.8");
        assertThat(b.sottoSoglia()).isTrue();
        assertThat(b.margineDiManovra().signum()).isEqualTo(-1);
    }

    @Test
    void unaVoceSenzaPropostaSiValutaAListinoENonSiRiduce() {
        Bilancio b = MargineStagione.valuta(BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(voce("A", 10, "50", null, false, false)), 0, true);
        assertThat(b.margine()).isEqualByComparingTo("100.0");
        assertThat(b.ricavoAttesoResiduo()).isEqualByComparingTo("1000.00");
        assertThat(b.riduzioni()).isEmpty();
    }

    @Test
    void conIlVincoloSpentoNonSiRiduceNulla() {
        Bilancio b = MargineStagione.valuta(d("100"), d("100"), List.of(voce("A", 10, "90", 50, true, false)), 0,
                false);
        assertThat(b.riduzioni()).isEmpty();
        assertThat(b.margine()).isEqualByComparingTo("-40.0");
        assertThat(b.sottoSoglia()).isTrue();
    }

    @Test
    void laSogliaPuoEssereDiversaDaZero() {
        // A: 10 pezzi, costo 50, sconto 50 -> prezzo 50, margine 0. Con soglia 10 serve ricavo 550: 50 -> 45 (prezzo 55)
        Bilancio b = MargineStagione.valuta(BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(voce("A", 10, "50", 50, true, false)), 10, true);
        assertThat(b.riduzioni().get(0).scontoNuovo()).isEqualTo(45);
        assertThat(b.riduzioni().get(0).margineNuovo()).isEqualByComparingTo("10.0");
        assertThat(b.margine()).isEqualByComparingTo("10.0");
        assertThat(b.sottoSoglia()).isFalse();
    }

    @Test
    void senzaVenditeNeGiacenzaIlMargineNonSiCalcola() {
        Bilancio b = MargineStagione.valuta(BigDecimal.ZERO, BigDecimal.ZERO, List.of(), 0, true);
        assertThat(b.margine()).isNull();
        assertThat(b.margineRealizzato()).isNull();
        assertThat(b.sottoSoglia()).isFalse();
        assertThat(b.pezziInGiacenza()).isEqualTo(0);
    }
}
