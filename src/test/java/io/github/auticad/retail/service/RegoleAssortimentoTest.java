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
 * Fase 12-bis: le regole del motore di assortimento con pochi numeri, senza database. I giorni alla fine della
 * stagione AI (31/12) sono 28 il 3/12, 27 il 4/12 e 21 il 10/12: con 3 settimane di consegna, il 3/12 resta
 * esattamente una settimana di vendita dopo l'arrivo e dal 4/12 il riassortimento AI è escluso.
 */
class RegoleAssortimentoTest {

    static final ParametriAssortimento P = ParametriAssortimento.predefiniti();
    static final LocalDate GIOVEDI_3_12 = LocalDate.of(2026, 12, 3);
    static final LocalDate VENERDI_4_12 = LocalDate.of(2026, 12, 4);

    // ------------------------------------------------------------------ stagioni

    @Test
    void peSiGestisceFinoAl30GiugnoEAiDalPrimoLuglio() {
        assertThat(RegoleAssortimento.gestita("PE", LocalDate.of(2026, 6, 30))).isTrue();
        assertThat(RegoleAssortimento.gestita("PE", LocalDate.of(2026, 7, 1))).isFalse();
        assertThat(RegoleAssortimento.gestita("AI", LocalDate.of(2026, 6, 30))).isFalse();
        assertThat(RegoleAssortimento.gestita("AI", LocalDate.of(2026, 7, 1))).isTrue();
        assertThat(RegoleAssortimento.gestita("AI", LocalDate.of(2026, 12, 31))).isTrue();
        assertThat(RegoleAssortimento.gestita("PE", LocalDate.of(2026, 1, 1))).isTrue();
    }

    @Test
    void ilContinuativoELeStagioniMancantiSonoSempreGestiti() {
        for (String stagione : new String[] {"CONTINUATIVO", null, "", "XX"}) {
            assertThat(RegoleAssortimento.gestita(stagione, LocalDate.of(2026, 3, 15))).isTrue();
            assertThat(RegoleAssortimento.gestita(stagione, LocalDate.of(2026, 12, 3))).isTrue();
            assertThat(RegoleAssortimento.fineStagione(stagione, GIOVEDI_3_12)).isNull();
        }
        assertThat(RegoleAssortimento.stagione(" pe ")).isEqualTo("PE");
    }

    @Test
    void ilCalendarioDelleStagioniDiDicembre() {
        assertThat(RegoleAssortimento.stagioniGestite(GIOVEDI_3_12)).containsExactly("AI", "CONTINUATIVO");
        assertThat(RegoleAssortimento.stagioniGestite(LocalDate.of(2026, 6, 30))).containsExactly("PE", "CONTINUATIVO");
        assertThat(RegoleAssortimento.fineStagione("AI", GIOVEDI_3_12)).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(RegoleAssortimento.giorniAllaFineStagione(GIOVEDI_3_12)).isEqualTo(28L);
        assertThat(RegoleAssortimento.giorniAllaFineStagione(VENERDI_4_12)).isEqualTo(27L);
        assertThat(RegoleAssortimento.giorniAllaFineStagione(LocalDate.of(2026, 12, 10))).isEqualTo(21L);
        assertThat(RegoleAssortimento.giorniAllaFineStagione(LocalDate.of(2026, 6, 30))).isEqualTo(0L);
    }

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
    void laStagioneFuoriFinestraNonHaProposte() {
        Decisione d = RegoleAssortimento.riassortimento(variante("PE", 0, 16), GIOVEDI_3_12, P, false);
        assertThat(d.esito()).isEqualTo(Esito.STAGIONE_NON_GESTITA);
        assertThat(d.proposta()).isNull();
    }

    @Test
    void laStagioneAiAFineDicembreAccorciaLOrizzonteEDal4DicembreEscludeIlRiordino() {
        // 3/12: 28 giorni alla fine, 21 di consegna, resta 1 settimana: ordino consegna + 1 = 4 settimane = 8 pezzi
        Decisione giovedi = RegoleAssortimento.riassortimento(variante("AI", 0, 16), GIOVEDI_3_12, P, false);
        assertThat(giovedi.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(giovedi.proposta().quantitaDaOrdinare()).isEqualTo(8L);
        assertThat(giovedi.proposta().motivo()).contains("1 settimane di vendita").contains("finisce il 31/12");

        // 2/12: 8 giorni dopo l'arrivo = 1,1428 settimane, 16 * 4,1428 / 8 = 8,28 -> 9
        Decisione mercoledi = RegoleAssortimento.riassortimento(variante("AI", 0, 16), LocalDate.of(2026, 12, 2), P,
                false);
        assertThat(mercoledi.proposta().quantitaDaOrdinare()).isEqualTo(9L);

        // 4/12: 27 giorni, la merce arriverebbe con meno di una settimana di stagione
        Decisione venerdi = RegoleAssortimento.riassortimento(variante("AI", 0, 16), VENERDI_4_12, P, false);
        assertThat(venerdi.esito()).isEqualTo(Esito.TROPPO_TARDI);
        assertThat(venerdi.proposta()).isNull();
    }

    @Test
    void aInizioStagioneLOrizzonteEQuelloPieno() {
        Decisione d = RegoleAssortimento.riassortimento(variante("AI", 0, 16), LocalDate.of(2026, 7, 1), P, false);
        assertThat(d.proposta().quantitaDaOrdinare()).isEqualTo(14L);
    }

    @Test
    void ilRiordinoESospesoSeLArticoloELento() {
        Decisione d = RegoleAssortimento.riassortimento(variante("CONTINUATIVO", 0, 16), GIOVEDI_3_12, P, true);
        assertThat(d.esito()).isEqualTo(Esito.SOSPESO_ARTICOLO_LENTO);
        assertThat(d.proposta()).isNull();
    }

    // ------------------------------------------------------------------ sconto

    @Test
    void unArticoloAiLentoSiSconta20PerCentoConIlMargineCalcolatoSulCosto() {
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 20, 4, "100.00", "50.00"), GIOVEDI_3_12, P);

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
        assertThat(p.motivo()).contains("Stagione AI fino al 31/12").contains("Sconto del 20%");
    }

    @Test
    void unArticoloFermoHaPrioritaAlta() {
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 5, 0, "100.00", "50.00"), GIOVEDI_3_12, P);
        assertThat(d.proposta().priorita()).isEqualTo(PrioritaAssortimento.ALTA);
        assertThat(d.proposta().coperturaSettimane()).isNull();
        assertThat(d.proposta().motivo()).contains("senza vendite");
    }

    @Test
    void seIlMargineNonBastaLoScontoSiRiduceAScaliniDiCinque() {
        // minimo 15% su costo 80 = prezzo 92,00; il 20% darebbe 80,00. Massimo esatto 8% -> 5%: 95,00, margine 18,8%
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 20, 4, "100.00", "80.00"), GIOVEDI_3_12, P);

        assertThat(d.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(d.proposta().scontoPercento()).isEqualTo(5);
        assertThat(d.proposta().prezzoScontato()).isEqualByComparingTo("95.00");
        assertThat(d.proposta().margineDopoScontoPercento()).isEqualByComparingTo("18.8");
        assertThat(d.proposta().motivo()).contains("ridotto dal 20%").contains("margine minimo del 15%");
    }

    @Test
    void senzaMargineNessunoScontoELArticoloSiConta() {
        // costo 90, listino 100: già il prezzo pieno è sotto il 15% di margine
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 20, 4, "100.00", "90.00"), GIOVEDI_3_12, P);
        assertThat(d.esito()).isEqualTo(Esito.SENZA_MARGINE);
        assertThat(d.proposta()).isNull();

        // listino mancante: stesso esito, nessuna eccezione
        assertThat(RegoleAssortimento.sconto(articolo("AI", 20, 4, null, "50.00"), GIOVEDI_3_12, P).esito())
                .isEqualTo(Esito.SENZA_MARGINE);
    }

    @Test
    void ilPrezzoScontatoNonScendeMaiSottoIlMinimoPerUnCentesimo() {
        // listino 19,99, costo 15,50: prezzo minimo 17,825; massimo sconto esatto 10,8% -> 10% = 17,991, arrotondato per eccesso a 18,00
        Decisione d = RegoleAssortimento.sconto(articolo("AI", 20, 4, "19.99", "15.50"), GIOVEDI_3_12, P);
        assertThat(d.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(d.proposta().scontoPercento()).isEqualTo(10);
        assertThat(d.proposta().prezzoScontato()).isEqualByComparingTo("18.00");
        assertThat(d.proposta().prezzoScontato().compareTo(new BigDecimal("17.825")) >= 0).isTrue();
    }

    @Test
    void ilContinuativoNonSiScontaEFuoriFinestraNonHaProposte() {
        assertThat(RegoleAssortimento.sconto(articolo("CONTINUATIVO", 20, 4, "100.00", "50.00"), GIOVEDI_3_12, P)
                .esito()).isEqualTo(Esito.NON_APPLICABILE);
        assertThat(RegoleAssortimento.sconto(articolo(null, 20, 4, "100.00", "50.00"), GIOVEDI_3_12, P)
                .esito()).isEqualTo(Esito.NON_APPLICABILE);
        assertThat(RegoleAssortimento.sconto(articolo("PE", 20, 4, "100.00", "50.00"), GIOVEDI_3_12, P)
                .esito()).isEqualTo(Esito.STAGIONE_NON_GESTITA);
        // PE in estate: stagione gestita e articolo lento -> sconto
        assertThat(RegoleAssortimento.sconto(articolo("PE", 20, 4, "100.00", "50.00"), LocalDate.of(2026, 6, 15), P)
                .esito()).isEqualTo(Esito.PROPOSTA);
    }

    @Test
    void unArticoloCheGiraNonSiSconta() {
        assertThat(RegoleAssortimento.sconto(articolo("AI", 5, 4, "100.00", "50.00"), GIOVEDI_3_12, P).esito())
                .isEqualTo(Esito.NON_NECESSARIO);
    }

    // ------------------------------------------------------------------ parametri

    @Test
    void iParametriFuoriDaiLimitiSonoRifiutati() {
        assertThat(ParametriAssortimento.predefiniti().leadTimeSettimane()).isEqualTo(3L);
        assertThatThrownBy(() -> new ParametriAssortimento(0, 4, 1, 12, 15, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ParametriAssortimento(3, 4, 1, 12, 15, 90))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ParametriAssortimento(3, 4, 1, 12, -1, 20))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ dati di prova

    private static Variante variante(String stagione, long giacenza, long venduto8) {
        return new Variante("MI01", "RUN-001-M-NERO", "Scarpa running", "Running", stagione, "M", "Nero", giacenza,
                venduto8);
    }

    private static Articolo articolo(String stagione, long giacenza, long venduto8, String listino, String costo) {
        return new Articolo("MI01", "OUT-001", "Giacca outdoor", "Outdoor", stagione, giacenza, venduto8,
                listino == null ? null : new BigDecimal(listino), new BigDecimal(costo));
    }
}
