package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import io.github.auticad.retail.dto.AnalisiOutlet;
import io.github.auticad.retail.dto.ConfrontoLiquidazione;
import io.github.auticad.retail.dto.ParametriSaldi;
import io.github.auticad.retail.service.MargineStagione.Voce;
import io.github.auticad.retail.service.RegoleOutlet.Riga;
import org.junit.jupiter.api.Test;

/** Fase 12-quater: il residuo all'outlet, con numeri calcolati a mano. */
class RegoleOutletTest {

    static final ParametriSaldi S = ParametriSaldi.predefiniti();

    static BigDecimal d(String s) {
        return new BigDecimal(s);
    }

    static Voce voce(String sku, long pezzi, String costo, Integer sconto) {
        return new Voce(sku, pezzi, d(costo), d("100.00"), sconto, true, false);
    }

    @Test
    void ilResiduoProiettatoTogliLeVenditeDelRitmoDelleOttoSettimane() {
        assertThat(RegoleOutlet.residuoProiettato(100, 28, 56)).isEqualTo(72);   // 28 * 56 / 56
        assertThat(RegoleOutlet.residuoProiettato(10, 8, 28)).isEqualTo(6);      // 8 * 28 / 56 = 4
        assertThat(RegoleOutlet.residuoProiettato(10, 56, 56)).isEqualTo(0);     // non scende sotto zero
        assertThat(RegoleOutlet.residuoProiettato(10, 1, 10)).isEqualTo(10);     // 1 * 10 / 56 = 0 per difetto
        assertThat(RegoleOutlet.residuoProiettato(10, 40, -5)).isEqualTo(10);    // dopo la fine dei saldi: nessuna vendita
    }

    @Test
    void analisiCommercialeEFinanziariaDelResiduo() {
        // fatturato 1000, costo 500. A: 10 pezzi, costo 40, sconto 30, 4 all'outlet. B: 20 pezzi, costo 40, listino, nessuno.
        AnalisiOutlet o = RegoleOutlet.analizza("MI01", "AI", "AI26", "SALDI", RegoleOutlet.PROIEZIONE, S, 0,
                d("1000"), d("500"), List.of(new Riga(voce("A", 10, "40", 30), 4), new Riga(voce("B", 20, "40", null), 0)));
        assertThat(o.pezziStagione()).isEqualTo(30);
        assertThat(o.pezziResiduo()).isEqualTo(4);
        assertThat(o.quotaResiduoPercento()).isEqualByComparingTo("13.3");
        assertThat(o.articoliInResiduo()).isEqualTo(1);
        assertThat(o.capitaleAlCosto()).isEqualByComparingTo("160.00");
        assertThat(o.ricavoAtteso()).isEqualByComparingTo("200.00");           // 4 * 50
        assertThat(o.utilePerditaVsCosto()).isEqualByComparingTo("40.00");
        // senza outlet: ricavo 1000 + 700 + 2000 = 3700, costo 500 + 400 + 800 = 1700 -> 117,6
        assertThat(o.margineSenzaOutlet()).isEqualByComparingTo("117.6");
        // con outlet: A 6 * 70 + 4 * 50 = 620 -> ricavo 3620 -> 112,9
        assertThat(o.margineConOutlet()).isEqualByComparingTo("112.9");
        assertThat(o.impattoMarginePunti()).isEqualByComparingTo("-4.7");
        assertThat(o.margineConOutletSottoSoglia()).isFalse();
        assertThat(o.scontoOutletPercento()).isEqualTo(50);
    }

    @Test
    void ilResiduoVendutoSottoCostoPortaIlMargineDiStagioneSottoSoglia() {
        // 10 pezzi, costo 80, tutti all'outlet a 50: ricavo 500 contro costo 800
        AnalisiOutlet o = RegoleOutlet.analizza("MI01", "PE", "PE26", "OUTLET", RegoleOutlet.RESIDUO_REALE, S, 0,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of(new Riga(voce("A", 10, "80", null), 10)));
        assertThat(o.utilePerditaVsCosto()).isEqualByComparingTo("-300.00");
        assertThat(o.margineSenzaOutlet()).isEqualByComparingTo("25.0");
        assertThat(o.margineConOutlet()).isEqualByComparingTo("-37.5");
        assertThat(o.impattoMarginePunti()).isEqualByComparingTo("-62.5");
        assertThat(o.margineConOutletSottoSoglia()).isTrue();
        assertThat(o.quotaResiduoPercento()).isEqualByComparingTo("100.0");
    }

    @Test
    void senzaResiduoNonCambiaNulla() {
        AnalisiOutlet o = RegoleOutlet.analizza("MI01", "AI", "AI26", "SALDI", RegoleOutlet.PROIEZIONE, S, 0,
                d("100"), d("50"), List.of(new Riga(voce("A", 10, "40", 30), 0)));
        assertThat(o.pezziResiduo()).isEqualTo(0);
        assertThat(o.articoliInResiduo()).isEqualTo(0);
        assertThat(o.impattoMarginePunti()).isEqualByComparingTo("0.0");
        assertThat(o.capitaleAlCosto()).isEqualByComparingTo("0.00");
    }

    @Test
    void ilResiduoNonPuoSuperareLaGiacenza() {
        AnalisiOutlet o = RegoleOutlet.analizza("MI01", "AI", "AI26", "SALDI", RegoleOutlet.PROIEZIONE, S, 0,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of(new Riga(voce("A", 5, "40", null), 99)));
        assertThat(o.pezziResiduo()).isEqualTo(5);
    }

    @Test
    void confrontoFraLiquidazioneAl70EOutletAl50() {
        // listino 100, costo 40, 20 pezzi: 70% -> 30 (ricavo 600, margine -25), outlet 50% -> 50 (ricavo 1000, margine +25).
        // L'outlet deve vendere il 60% dei pezzi per eguagliare la liquidazione (30 / 50)
        ConfrontoLiquidazione c = RegoleOutlet.confronto("MI01", "A", "Articolo A", "Giacche", "AI", 20, d("100.00"),
                d("40.00"), S);
        assertThat(c.prezzoLiquidazione()).isEqualByComparingTo("30.00");
        assertThat(c.prezzoOutlet()).isEqualByComparingTo("50.00");
        assertThat(c.ricavoLiquidazione()).isEqualByComparingTo("600.00");
        assertThat(c.ricavoOutlet()).isEqualByComparingTo("1000.00");
        assertThat(c.differenzaOutletMenoLiquidazione()).isEqualByComparingTo("400.00");
        assertThat(c.margineLiquidazionePercento()).isEqualByComparingTo("-25.0");
        assertThat(c.margineOutletPercento()).isEqualByComparingTo("25.0");
        assertThat(c.quotaOutletDiPareggio()).isEqualByComparingTo("60.0");
    }

    @Test
    void conCostoZeroIMarginiNonSiCalcolano() {
        ConfrontoLiquidazione c = RegoleOutlet.confronto("MI01", "A", "Articolo A", "Giacche", "AI", 3, d("100.00"),
                d("0.00"), S);
        assertThat(c.margineLiquidazionePercento()).isNull();
        assertThat(c.margineOutletPercento()).isNull();
    }
}
