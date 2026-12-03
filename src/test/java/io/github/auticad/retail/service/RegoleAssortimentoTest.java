package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.ParametriAssortimento;
import io.github.auticad.retail.dto.PrioritaAssortimento;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.service.RegoleAssortimento.Articolo;
import io.github.auticad.retail.service.RegoleAssortimento.Decisione;
import io.github.auticad.retail.service.RegoleAssortimento.Esito;
import io.github.auticad.retail.service.RegoleAssortimento.Variante;
import org.junit.jupiter.api.Test;

/**
 * Fase 12-bis, riletta nella 12-ter: le regole del motore di assortimento con pochi numeri, senza database.
 * AI26: stagione piena fino al 2/12, pre-saldi dal 3/12 (promozioni vietate), saldi dal 2/1/2027. Il prezzo pieno
 * finisce l'1/1/2027: 30 giorni dal 2/12, 29 dal 3/12, 28 dal 4/12, 27 dal 5/12. Con 3 settimane di consegna dopo
 * l'arrivo restano 9, 8, 7 e 6 giorni: dal 5/12 il riassortimento AI è escluso (meno di una settimana).
 */
class RegoleAssortimentoTest {

    static final ParametriAssortimento P = ParametriAssortimento.predefiniti();
    static final LocalDate MERCOLEDI_2_12 = LocalDate.of(2026, 12, 2);
    static final LocalDate GIOVEDI_3_12 = LocalDate.of(2026, 12, 3);
    static final LocalDate VENERDI_4_12 = LocalDate.of(2026, 12, 4);
    static final LocalDate SABATO_5_12 = LocalDate.of(2026, 12, 5);

    // ------------------------------------------------------------------ articolo lento

    @Test
    void unArticoloELentoSottoUnPezzoASettimanaESopraDodiciSettimaneDiCopertura() {
        assertThat(RegoleAssortimento.articoloLento(10, 4, P)).isTrue();    // 0,5 a settimana, 20 settimane
        assertThat(RegoleAssortimento.articoloLento(5, 4, P)).isFalse();    // 10 settimane: sotto la soglia
        assertThat(RegoleAssortimento.articoloLento(6, 4, P)).isFalse();    // esattamente 12 settimane: non oltre
        assertThat(RegoleAssortimento.articoloLento(7, 4, P)).isTrue();     // 14 settimane
        assertThat(RegoleAssortimento.articoloLento(100, 8, P)).isFalse();  // 1 pezzo a settimana: non meno di 1
        assertThat(RegoleAssortimento.articoloLento(3, 0, P)).isTrue();     // fermo
        assertThat(RegoleAssortimento.articoloLento(0, 0, P)).isFalse();    // niente giacenza, niente da scontare
    }

    // ------------------------------------------------------------------ riassortimento

    @Test
    void laVarianteAZeroDelContinuativoSiRiordinaPerConsegnaEQuattroSettimane() {
        // 16 pezzi in 8 settimane = 2 a settimana; (3 + 4) settimane = 14 pezzi, giacenza 0
        Decisione d = RegoleAssortimento.riassortimento(variante("CONTINUATIVO", 0, 16), GIOVEDI_3_12, P, false);

        assertThat(d.esito()).isEqualTo(Esito.PROPOSTA);
        PropostaAssortimento p = d.proposta();
        assertThat(p.azione()).isEqualTo(AzioneAssortimento.RIASSORTIMENTO);
        assertThat(p.priorita()).isEqualTo(PrioritaAssortimento.ALTA);
        assertThat(p.quantitaDaOrdinare()).isEqualTo(14L);
        assertThat(p.vendutoSettimanale()).isEqualByComparingTo("2.00");
        assertThat(p.coperturaSettimane()).isEqualByComparingTo("0.0");
        assertThat(p.scontoPercento()).isNull();
        assertThat(p.fase()).isEqualTo("IN_STAGIONE");
        assertThat(p.applicaDal()).isNull();
        assertThat(p.motivo()).contains("Variante a zero").contains("14 pezzi").contains("3 di consegna");
    }

    @Test
    void conUnPoDiGiacenzaLaQuantitaSiRiduceELaPrioritaEMedia() {
        Decisione d = RegoleAssortimento.riassortimento(variante("CONTINUATIVO", 3, 16), GIOVEDI_3_12, P, false);

        assertThat(d.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(d.proposta().quantitaDaOrdinare()).isEqualTo(11L);          // 14 - 3
        assertThat(d.proposta().priorita()).isEqualTo(PrioritaAssortimento.MEDIA);
        assertThat(d.proposta().coperturaSettimane()).isEqualByComparingTo("1.5");
    }

    @Test
    void laGiacenzaCheCopreLaConsegnaONonVendutoNonProduceProposte() {
        // 6 pezzi con 2 a settimana coprono esattamente le 3 settimane di consegna: niente
        assertThat(RegoleAssortimento.riassortimento(variante("CONTINUATIVO", 6, 16), GIOVEDI_3_12, P, false).esito())
                .isEqualTo(Esito.NON_NECESSARIO);
        assertThat(RegoleAssortimento.riassortimento(variante("CONTINUATIVO", 0, 0), GIOVEDI_3_12, P, false).esito())
                .isEqualTo(Esito.NON_NECESSARIO);
    }

    @Test
    void laStagioneInOutletOInSaldiNonSiRiordina() {
        // PE26 a dicembre 2026 è in outlet
        Decisione outlet = RegoleAssortimento.riassortimento(variante("PE", 0, 16), GIOVEDI_3_12, P, false);
        assertThat(outlet.esito()).isEqualTo(Esito.FUORI_FASE);
        assertThat(outlet.proposta()).isNull();

        // AI26 dal 2/1/2027 è in saldi, dall'1/3/2027 in outlet
        assertThat(RegoleAssortimento.riassortimento(variante("AI", 0, 16), LocalDate.of(2027, 1, 2), P, false)
                .esito()).isEqualTo(Esito.FUORI_FASE);
        assertThat(RegoleAssortimento.riassortimento(variante("AI", 0, 16), LocalDate.of(2027, 3, 1), P, false)
                .esito()).isEqualTo(Esito.FUORI_FASE);
    }

    @Test
    void laStagioneAiFinoAlPrimoGennaioAccorciaLOrizzonteEDal5DicembreEscludeIlRiordino() {
        // 2/12 (stagione piena): 30 giorni, 21 di consegna, restano 9 giorni = 1,2857 settimane:
        // 16 * (1,2857 + 3) / 8 = 8,57 -> 9
        Decisione mercoledi = RegoleAssortimento.riassortimento(variante("AI", 0, 16), MERCOLEDI_2_12, P, false);
        assertThat(mercoledi.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(mercoledi.proposta().quantitaDaOrdinare()).isEqualTo(9L);
        assertThat(mercoledi.proposta().fase()).isEqualTo("IN_STAGIONE");

        // 3/12 (pre-saldi: il riordino a prezzo pieno vale ancora): 29 giorni, restano 8 = 1,1428 settimane:
        // 16 * (1,1428 + 3) / 8 = 8,28 -> 9
        Decisione giovedi = RegoleAssortimento.riassortimento(variante("AI", 0, 16), GIOVEDI_3_12, P, false);
        assertThat(giovedi.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(giovedi.proposta().quantitaDaOrdinare()).isEqualTo(9L);
        assertThat(giovedi.proposta().fase()).isEqualTo("PRE_SALDI");
        assertThat(giovedi.proposta().motivo()).contains("1,1 settimane di vendita")
                .contains("prezzo pieno AI26 finisce il 01/01");

        // 4/12: 28 giorni, resta esattamente una settimana: 16 * 4 / 8 = 8
        Decisione venerdi = RegoleAssortimento.riassortimento(variante("AI", 0, 16), VENERDI_4_12, P, false);
        assertThat(venerdi.proposta().quantitaDaOrdinare()).isEqualTo(8L);
        assertThat(venerdi.proposta().motivo()).contains("1 settimane di vendita");

        // 5/12: 27 giorni, la merce arriverebbe con meno di una settimana di prezzo pieno
        Decisione sabato = RegoleAssortimento.riassortimento(variante("AI", 0, 16), SABATO_5_12, P, false);
        assertThat(sabato.esito()).isEqualTo(Esito.TROPPO_TARDI);
        assertThat(sabato.proposta()).isNull();
    }

    @Test
    void aInizioStagioneLOrizzonteEQuelloPieno() {
        Decisione d = RegoleAssortimento.riassortimento(variante("AI", 0, 16), LocalDate.of(2026, 7, 1), P, false);
        assertThat(d.proposta().quantitaDaOrdinare()).isEqualTo(14L);

        // anche la PE27, a marzo, ha ancora tutto l'orizzonte (il prezzo pieno finisce il 2/7)
        Decisione pe = RegoleAssortimento.riassortimento(variante("PE", 0, 16), LocalDate.of(2027, 3, 15), P, false);
        assertThat(pe.proposta().quantitaDaOrdinare()).isEqualTo(14L);
    }

    @Test
    void ilRiordinoESospesoSeLArticoloELento() {
        Decisione d = RegoleAssortimento.riassortimento(variante("CONTINUATIVO", 0, 16), GIOVEDI_3_12, P, true);
        assertThat(d.esito()).isEqualTo(Esito.SOSPESO_ARTICOLO_LENTO);
        assertThat(d.proposta()).isNull();
    }

    // ------------------------------------------------------------------ sconto standard (stagione piena)

    @Test
    void unArticoloAiLentoSiSconta20PerCentoConIlMargineCalcolatoSulCosto() {
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 20, 4, "100.00", "50.00"), MERCOLEDI_2_12, P);

        assertThat(d.esito()).isEqualTo(Esito.PROPOSTA);
        PropostaAssortimento p = d.proposta();
        assertThat(p.azione()).isEqualTo(AzioneAssortimento.SCONTO);
        assertThat(p.scontoPercento()).isEqualTo(20);
        assertThat(p.prezzoScontato()).isEqualByComparingTo("80.00");
        assertThat(p.margineDopoScontoPercento()).isEqualByComparingTo("60.0");   // (80 - 50) / 50
        assertThat(p.capitaleImmobilizzato()).isEqualByComparingTo("1000.00");    // 20 pezzi a costo 50
        assertThat(p.priorita()).isEqualTo(PrioritaAssortimento.MEDIA);
        assertThat(p.taglia()).isNull();
        assertThat(p.quantitaDaOrdinare()).isNull();
        assertThat(p.fase()).isEqualTo("IN_STAGIONE");
        assertThat(p.applicaDal()).isNull();
        assertThat(p.settimanaSaldi()).isNull();
        assertThat(p.motivo()).contains("Stagione AI26 a prezzo pieno fino al 01/01").contains("Sconto del 20%");
    }

    @Test
    void unArticoloFermoHaPrioritaAlta() {
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 5, 0, "100.00", "50.00"), MERCOLEDI_2_12, P);
        assertThat(d.proposta().priorita()).isEqualTo(PrioritaAssortimento.ALTA);
        assertThat(d.proposta().coperturaSettimane()).isNull();
        assertThat(d.proposta().motivo()).contains("senza vendite");
    }

    @Test
    void seIlMargineNonBastaLoScontoSiRiduceAScaliniDiCinque() {
        // minimo 15% su costo 80 = prezzo 92,00; il 20% darebbe 80,00. Massimo esatto 8% -> 5%: 95,00, margine 18,8%
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 20, 4, "100.00", "80.00"), MERCOLEDI_2_12, P);

        assertThat(d.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(d.proposta().scontoPercento()).isEqualTo(5);
        assertThat(d.proposta().prezzoScontato()).isEqualByComparingTo("95.00");
        assertThat(d.proposta().margineDopoScontoPercento()).isEqualByComparingTo("18.8");
        assertThat(d.proposta().motivo()).contains("ridotto dal 20%").contains("margine minimo del 15%");
    }

    @Test
    void senzaMargineNessunoScontoELArticoloSiConta() {
        // costo 90, listino 100: già il prezzo pieno è sotto il 15% di margine
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 20, 4, "100.00", "90.00"), MERCOLEDI_2_12, P);
        assertThat(d.esito()).isEqualTo(Esito.SENZA_MARGINE);
        assertThat(d.proposta()).isNull();

        // listino mancante: stesso esito, nessuna eccezione
        assertThat(RegoleAssortimento.sconto(articolo("AI", 20, 4, null, "50.00"), MERCOLEDI_2_12, P).esito())
                .isEqualTo(Esito.SENZA_MARGINE);
    }

    @Test
    void ilPrezzoScontatoNonScendeMaiSottoIlMinimoPerUnCentesimo() {
        // listino 19,99, costo 15,50: prezzo minimo 17,825; massimo sconto esatto 10,8% -> 10% = 17,991, per eccesso 18,00
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 20, 4, "19.99", "15.50"), MERCOLEDI_2_12, P);
        assertThat(d.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(d.proposta().scontoPercento()).isEqualTo(10);
        assertThat(d.proposta().prezzoScontato()).isEqualByComparingTo("18.00");
        assertThat(d.proposta().prezzoScontato().compareTo(new BigDecimal("17.825")) >= 0).isTrue();
    }

    @Test
    void ilContinuativoNonSiScontaELOutletNonHaProposte() {
        assertThat(RegoleAssortimento.sconto(articolo("CONTINUATIVO", 20, 4, "100.00", "50.00"), MERCOLEDI_2_12, P)
                .esito()).isEqualTo(Esito.NON_APPLICABILE);
        assertThat(RegoleAssortimento.sconto(articolo(null, 20, 4, "100.00", "50.00"), MERCOLEDI_2_12, P)
                .esito()).isEqualTo(Esito.NON_APPLICABILE);
        // PE26 a dicembre è in outlet
        assertThat(RegoleAssortimento.sconto(articolo("PE", 20, 4, "100.00", "50.00"), GIOVEDI_3_12, P)
                .esito()).isEqualTo(Esito.FUORI_FASE);
        // PE26 a maggio è in stagione piena (il divieto parte il 4/6): sconto standard
        Decisione maggio = RegoleAssortimento.sconto(articolo("PE", 20, 4, "100.00", "50.00"),
                LocalDate.of(2026, 5, 15), P);
        assertThat(maggio.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(maggio.proposta().fase()).isEqualTo("IN_STAGIONE");
    }

    @Test
    void unArticoloCheGiraNonSiSconta() {
        assertThat(RegoleAssortimento.sconto(articolo("AI", 5, 4, "100.00", "50.00"), MERCOLEDI_2_12, P).esito())
                .isEqualTo(Esito.NON_NECESSARIO);
    }

    @Test
    void daiPreSaldiInPoiLoScontoStandardNonSiProponePiu() {
        // 3/12: pre-saldi, promozioni vietate: la proposta è lo sconto programmato dal 2/1, non il 20% di oggi
        PropostaAssortimento p = RegoleAssortimento.sconto(articolo("AI", 20, 4, "100.00", "50.00"), GIOVEDI_3_12, P)
                .proposta();
        assertThat(p.fase()).isEqualTo("PRE_SALDI");
        assertThat(p.scontoPercento()).isEqualTo(30);
        assertThat(p.applicaDal()).isEqualTo(LocalDate.of(2027, 1, 2));
    }

    // ------------------------------------------------------------------ parametri

    @Test
    void iParametriFuoriDaiLimitiSonoRifiutati() {
        assertThat(ParametriAssortimento.predefiniti().leadTimeSettimane()).isEqualTo(3);
        assertThat(ParametriAssortimento.predefiniti().giorniDivietoPromozioni()).isEqualTo(30);
        // il costruttore a 6 parametri della 12-bis vale come prima, con il divieto lombardo di 30 giorni
        assertThat(new ParametriAssortimento(3, 4, 1, 12, 15, 20).giorniDivietoPromozioni()).isEqualTo(30);
        assertThatThrownBy(() -> new ParametriAssortimento(0, 4, 1, 12, 15, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ParametriAssortimento(3, 4, 1, 12, 15, 90))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ParametriAssortimento(3, 4, 1, 12, -1, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ParametriAssortimento(3, 4, 1, 12, 15, 20, 91))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ParametriAssortimento(3, 4, 1, 12, 15, 20, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ dati di prova

    private static Variante variante(String stagione, long giacenza, long venduto8) {
        return new Variante("MI01", "RUN-001-M-NERO", "Scarpa running", "Running", stagione, "M", "Nero", giacenza,
                venduto8);
    }

    /** venduto2 = 1 se l'articolo ha venduto qualcosa, 0 se è fermo (venduto8 = 0). */
    private static Articolo articolo(String stagione, long giacenza, long venduto8, String listino, String costo) {
        return new Articolo("MI01", "OUT-001", "Giacca outdoor", "Outdoor", stagione, giacenza, venduto8,
                venduto8 == 0 ? 0 : 1, listino == null ? null : new BigDecimal(listino), new BigDecimal(costo));
    }
}
