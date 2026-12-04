package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import io.github.auticad.retail.dto.ParametriAssortimento;
import io.github.auticad.retail.dto.ParametriSaldi;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.service.RegoleAssortimento.Articolo;
import io.github.auticad.retail.service.RegoleAssortimento.Decisione;
import io.github.auticad.retail.service.RegoleAssortimento.Esito;
import org.junit.jupiter.api.Test;

/**
 * Fase 12-ter: il programma saldi con pochi numeri, senza database. Saldi AI26: dal 2/1/2027 (sabato) al 28/2/2027.
 * Il giorno 0 è il 2/1; la settimana 2 comincia il 9/1; il primo mese (30 giorni) finisce il 31/1; gli ultimi 7 giorni
 * sono 22-28/2 (settimane 8 e 9 per numero, perché i saldi durano 8 settimane e 2 giorni). Articolo di prova: listino 100, costo 50, 20 pezzi, 4 venduti in 8 settimane (lento: 0,5 a settimana,
 * 40 settimane di copertura).
 */
class RegoleSaldiTest {

    static final ParametriAssortimento P = ParametriAssortimento.predefiniti();
    static final ParametriSaldi S = ParametriSaldi.pavimentoAlCosto();

    static final LocalDate PRE_SALDI = LocalDate.of(2026, 12, 3);
    static final LocalDate SETTIMANA_1 = LocalDate.of(2027, 1, 2);
    static final LocalDate SETTIMANA_2 = LocalDate.of(2027, 1, 9);
    static final LocalDate SETTIMANA_5 = LocalDate.of(2027, 1, 30);
    static final LocalDate SETTIMANA_6 = LocalDate.of(2027, 2, 6);
    static final LocalDate SETTIMANA_7 = LocalDate.of(2027, 2, 14);
    static final LocalDate ULTIMA_SETTIMANA = LocalDate.of(2027, 2, 22);

    // ------------------------------------------------------------------ settimane e margine

    @Test
    void leSettimaneDeiSaldiPartonoDalPrimoGiorno() {
        CalendarioStagioni.Periodo ai = CalendarioStagioni.periodo("AI", SETTIMANA_1, 30).orElseThrow();
        assertThat(RegoleSaldi.settimana(ai, LocalDate.of(2027, 1, 2))).isEqualTo(1);
        assertThat(RegoleSaldi.settimana(ai, LocalDate.of(2027, 1, 8))).isEqualTo(1);
        assertThat(RegoleSaldi.settimana(ai, LocalDate.of(2027, 1, 9))).isEqualTo(2);
        assertThat(RegoleSaldi.settimana(ai, LocalDate.of(2027, 2, 28))).isEqualTo(9);   // giorno 57
        assertThat(RegoleSaldi.ultimaSettimana(ai, LocalDate.of(2027, 2, 21))).isFalse();
        assertThat(RegoleSaldi.ultimaSettimana(ai, LocalDate.of(2027, 2, 22))).isTrue();
        assertThat(RegoleSaldi.ultimaSettimana(ai, LocalDate.of(2027, 2, 28))).isTrue();
        assertThat(RegoleSaldi.ultimaSettimana(ai, LocalDate.of(2027, 3, 1))).isFalse();
    }

    @Test
    void ilMargineMinimoValeUnMeseDaiSaldiPoiIlPavimentoESoloIlCosto() {
        CalendarioStagioni.Periodo ai = CalendarioStagioni.periodo("AI", SETTIMANA_1, 30).orElseThrow();
        assertThat(RegoleSaldi.margineMinimo(ai, LocalDate.of(2027, 1, 31), S)).isEqualTo(10);   // giorno 29
        assertThat(RegoleSaldi.margineMinimo(ai, LocalDate.of(2027, 2, 1), S)).isEqualTo(0);     // giorno 30
    }

    @Test
    void iPredefinitiDellaFase12QuaterNonHannoPavimentoSulSingoloArticoloDopoIlPrimoMese() {
        CalendarioStagioni.Periodo ai = CalendarioStagioni.periodo("AI", SETTIMANA_1, 30).orElseThrow();
        ParametriSaldi nuovi = ParametriSaldi.predefiniti();
        assertThat(RegoleSaldi.margineMinimo(ai, LocalDate.of(2027, 1, 31), nuovi)).isEqualTo(10);
        assertThat(RegoleSaldi.margineMinimo(ai, LocalDate.of(2027, 2, 1), nuovi)).isNull();
        assertThat(nuovi.scontoOutlet()).isEqualTo(50);
        assertThat(nuovi.margineStagioneMinimo()).isEqualTo(0);
        // il pavimento al costo della 12-ter resta disponibile come parametro
        assertThat(ParametriSaldi.pavimentoAlCosto().margineMinimoDopoPrimoMese()).isEqualTo(0);
    }

    @Test
    void senzaPavimentoSulSingoloArticoloDopoIlPrimoMeseLoScontoNonSiRiduce() {
        // listino 100, costo 95: al 50% il margine è -47,4; con il pavimento a 0 (12-ter) non c'è sconto possibile,
        // senza pavimento (12-quater) lo sconto resta 50 e il vincolo passa al margine di stagione
        Articolo e = new Articolo("MI01", "E", "Articolo E", "Giacche", "AI", 10, 0, 0, new BigDecimal("100.00"),
                new BigDecimal("95.00"));
        LocalDate giorno = LocalDate.of(2027, 2, 15);
        CalendarioStagioni.Periodo ai = CalendarioStagioni.periodo("AI", giorno, 30).orElseThrow();
        Decisione vecchia = RegoleSaldi.sconto(e, ai, giorno, false, P, ParametriSaldi.pavimentoAlCosto(), false);
        assertThat(vecchia.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(vecchia.proposta().scontoPercento()).isEqualTo(5);
        Decisione nuova = RegoleSaldi.sconto(e, ai, giorno, false, P, ParametriSaldi.predefiniti(), false);
        assertThat(nuova.esito()).isEqualTo(Esito.PROPOSTA);
        assertThat(nuova.proposta().scontoPercento()).isEqualTo(50);
        assertThat(nuova.proposta().margineDopoScontoPercento()).isEqualByComparingTo("-47.4");
    }

    // ------------------------------------------------------------------ scalare

    @Test
    void laPrimaSettimanaUnArticoloLentoVaAl30PerCento() {
        Decisione d = RegoleSaldi.sconto(articolo(20, 4, 1, "100.00", "50.00"), periodo(), SETTIMANA_1, false, P, S,
                false);

        assertThat(d.esito()).isEqualTo(Esito.PROPOSTA);
        PropostaAssortimento p = d.proposta();
        assertThat(p.scontoPercento()).isEqualTo(30);
        assertThat(p.prezzoScontato()).isEqualByComparingTo("70.00");
        assertThat(p.margineDopoScontoPercento()).isEqualByComparingTo("40.0");
        assertThat(p.fase()).isEqualTo("SALDI");
        assertThat(p.settimanaSaldi()).isEqualTo(1);
        assertThat(p.applicaDal()).isNull();
        assertThat(p.stagione()).isEqualTo("AI");
        assertThat(p.capitaleImmobilizzato()).isEqualByComparingTo("1000.00");
        assertThat(p.motivo()).contains("Saldi AI26, settimana 1").contains("dal 02/01/2027 al 28/02/2027")
                .contains("Sconto del 30%");
    }

    @Test
    void ogniSettimanaLentoSaleDiCinquePuntiEFermoDiDieci() {
        Articolo lento = articolo(20, 4, 1, "100.00", "50.00");
        Articolo fermo = articolo(20, 4, 0, "100.00", "50.00");

        PropostaAssortimento l2 = RegoleSaldi.sconto(lento, periodo(), SETTIMANA_2, false, P, S, false).proposta();
        assertThat(l2.scontoPercento()).isEqualTo(35);
        assertThat(l2.prezzoScontato()).isEqualByComparingTo("65.00");
        assertThat(l2.margineDopoScontoPercento()).isEqualByComparingTo("30.0");

        PropostaAssortimento f2 = RegoleSaldi.sconto(fermo, periodo(), SETTIMANA_2, false, P, S, false).proposta();
        assertThat(f2.scontoPercento()).isEqualTo(40);
        assertThat(f2.prezzoScontato()).isEqualByComparingTo("60.00");
        assertThat(f2.margineDopoScontoPercento()).isEqualByComparingTo("20.0");
        assertThat(f2.motivo()).contains("nessuna vendita da 2 settimane");
    }

    @Test
    void ilPrimoMeseIlMargineDelDieciPerCentoRiduceLoScontoAScalini() {
        // settimana 5 (giorno 28): il lento salirebbe al 50, prezzo 50 contro il minimo 55 (costo 50 + 10%): 45
        PropostaAssortimento p = RegoleSaldi.sconto(articolo(20, 4, 1, "100.00", "50.00"), periodo(), SETTIMANA_5,
                false, P, S, false).proposta();

        assertThat(p.scontoPercento()).isEqualTo(45);
        assertThat(p.prezzoScontato()).isEqualByComparingTo("55.00");
        assertThat(p.margineDopoScontoPercento()).isEqualByComparingTo("10.0");
        assertThat(p.motivo()).contains("ridotto dal 50%").contains("margine minimo del 10%");
    }

    @Test
    void dopoIlPrimoMeseIlPavimentoEIlCostoEIlTettoEIl50() {
        // settimana 6 (giorno 35): 50%, prezzo 50 = costo, margine 0
        PropostaAssortimento p = RegoleSaldi.sconto(articolo(20, 4, 1, "100.00", "50.00"), periodo(), SETTIMANA_6,
                false, P, S, false).proposta();
        assertThat(p.scontoPercento()).isEqualTo(50);
        assertThat(p.prezzoScontato()).isEqualByComparingTo("50.00");
        assertThat(p.margineDopoScontoPercento()).isEqualByComparingTo("0.0");

        // costo 60: il 50% (prezzo 50) scenderebbe sotto costo, quindi 40% (prezzo 60)
        PropostaAssortimento c = RegoleSaldi.sconto(articolo(20, 4, 1, "100.00", "60.00"), periodo(), SETTIMANA_6,
                false, P, S, false).proposta();
        assertThat(c.scontoPercento()).isEqualTo(40);
        assertThat(c.prezzoScontato()).isEqualByComparingTo("60.00");
        assertThat(c.margineDopoScontoPercento()).isEqualByComparingTo("0.0");
    }

    @Test
    void ilTettoNonSiSuperaPrimaDellUltimaSettimana() {
        // fermo alla settimana 7 (14/2): 30 + 10 * 6 sarebbe 90, il tetto lo ferma a 50
        PropostaAssortimento p = RegoleSaldi.sconto(articolo(20, 4, 0, "100.00", "50.00"), periodo(),
                SETTIMANA_7, false, P, S, false).proposta();
        assertThat(p.scontoPercento()).isEqualTo(50);
        assertThat(p.settimanaSaldi()).isEqualTo(7);
    }

    // ------------------------------------------------------------------ i più fermi

    @Test
    void iPiuFermiPartonoAl50ESeIlMargineNonBastaScendonoA45() {
        // costo 40: il 50% dà prezzo 50 >= 44 (costo + 10%)
        PropostaAssortimento p = RegoleSaldi.sconto(articolo(20, 4, 1, "100.00", "40.00"), periodo(), SETTIMANA_1,
                false, P, S, true).proposta();
        assertThat(p.scontoPercento()).isEqualTo(50);
        assertThat(p.margineDopoScontoPercento()).isEqualByComparingTo("25.0");
        assertThat(p.motivo()).contains("tra i più fermi: parte già al 50%");

        // costo 50: il 50% dà prezzo 50 < 55, si scende al 45
        PropostaAssortimento r = RegoleSaldi.sconto(articolo(20, 4, 1, "100.00", "50.00"), periodo(), SETTIMANA_1,
                false, P, S, true).proposta();
        assertThat(r.scontoPercento()).isEqualTo(45);
    }

    @Test
    void laTrancheDeiPiuFermiRispettaLaQuotaDelloStockELOrdineDiFermezza() {
        // stock della stagione 150 pezzi, quota 15% = 22 pezzi (parte intera)
        List<Articolo> lenti = List.of(
                articolo("A", 10, 0, 0, "100.00", "40.00"),   // fermo, capitale 400
                articolo("B", 15, 0, 0, "100.00", "50.00"),   // fermo, ma il 50% non regge il margine del 10%
                articolo("C", 10, 1, 0, "100.00", "40.00"),   // 1 pezzo venduto, capitale 400
                articolo("D", 8, 2, 1, "100.00", "40.00"));   // 2 pezzi venduti

        // A (10) e C (20) ci stanno, D porterebbe a 28 > 22: ci si ferma. B non entra e non consuma quota
        assertThat(RegoleSaldi.tranchePiuFermi(lenti, 150, S, 10)).containsExactlyInAnyOrder("A", "C");
    }

    @Test
    void dopoIlPrimoMeseAncheIlCostoAlCinquantaEntraNellaTranche() {
        List<Articolo> lenti = List.of(
                articolo("A", 10, 0, 0, "100.00", "40.00"),   // capitale 400
                articolo("B", 15, 0, 0, "100.00", "50.00"));  // capitale 750: a parità di vendite viene prima

        // quota 22: B (15) entra, poi A porterebbe a 25 > 22
        assertThat(RegoleSaldi.tranchePiuFermi(lenti, 150, S, 0)).containsExactly("B");
    }

    @Test
    void conUnoStockPiccoloLaTrancheEVuota() {
        List<Articolo> lenti = List.of(articolo("A", 10, 0, 0, "100.00", "40.00"));
        // 15% di 60 = 9 pezzi: l'unico candidato ne ha 10
        assertThat(RegoleSaldi.tranchePiuFermi(lenti, 60, S, 10)).isEmpty();
        assertThat(RegoleSaldi.tranchePiuFermi(List.of(), 1000, S, 10)).isEqualTo(Set.of());
    }

    // ------------------------------------------------------------------ ultima settimana

    @Test
    void nellUltimaSettimanaGliArticoliFermiVannoAl70AncheSottoCosto() {
        PropostaAssortimento p = RegoleSaldi.sconto(articolo(20, 4, 0, "100.00", "50.00"), periodo(),
                ULTIMA_SETTIMANA, false, P, S, false).proposta();

        assertThat(p.scontoPercento()).isEqualTo(70);
        assertThat(p.prezzoScontato()).isEqualByComparingTo("30.00");
        assertThat(p.margineDopoScontoPercento()).isEqualByComparingTo("-40.0");
        assertThat(p.settimanaSaldi()).isEqualTo(8);   // 22/2 è il giorno 51
        assertThat(p.motivo()).contains("Ultima settimana").contains("confrontalo con l'outlet");
    }

    @Test
    void nellUltimaSettimanaChiHaVendutoRestaAlTetto() {
        PropostaAssortimento p = RegoleSaldi.sconto(articolo(20, 4, 1, "100.00", "50.00"), periodo(),
                ULTIMA_SETTIMANA, false, P, S, false).proposta();
        assertThat(p.scontoPercento()).isEqualTo(50);
        assertThat(p.prezzoScontato()).isEqualByComparingTo("50.00");
    }

    @Test
    void ilSettantaSiApplicaSoloNellaFasciaDiListinoConcordata() {
        ParametriSaldi fascia = new ParametriSaldi(30, 50, 15, 5, 10, 50, 70, 10, 0, 30, new BigDecimal("150.00"),
                new BigDecimal("300.00"));

        // listino 100 fuori fascia: resta al tetto
        PropostaAssortimento fuori = RegoleSaldi.sconto(articolo(20, 4, 0, "100.00", "50.00"), periodo(),
                ULTIMA_SETTIMANA, false, P, fascia, false).proposta();
        assertThat(fuori.scontoPercento()).isEqualTo(50);

        // listino 200 in fascia: 70
        PropostaAssortimento dentro = RegoleSaldi.sconto(articolo(20, 4, 0, "200.00", "100.00"), periodo(),
                ULTIMA_SETTIMANA, false, P, fascia, false).proposta();
        assertThat(dentro.scontoPercento()).isEqualTo(70);
        assertThat(dentro.prezzoScontato()).isEqualByComparingTo("60.00");

        // estremi della fascia compresi
        assertThat(RegoleSaldi.inFascia(new BigDecimal("150.00"), fascia)).isTrue();
        assertThat(RegoleSaldi.inFascia(new BigDecimal("300.00"), fascia)).isTrue();
        assertThat(RegoleSaldi.inFascia(new BigDecimal("300.01"), fascia)).isFalse();
    }

    // ------------------------------------------------------------------ pre-saldi

    @Test
    void inPreSaldiLoScontoEProgrammatoPerIlPrimoGiornoDeiSaldi() {
        PropostaAssortimento p = RegoleAssortimento.sconto(articolo(20, 4, 1, "100.00", "50.00"), PRE_SALDI, P, S,
                false).proposta();

        assertThat(p.fase()).isEqualTo("PRE_SALDI");
        assertThat(p.applicaDal()).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(p.settimanaSaldi()).isEqualTo(1);
        assertThat(p.scontoPercento()).isEqualTo(30);
        assertThat(p.prezzoScontato()).isEqualByComparingTo("70.00");
        assertThat(p.motivo()).contains("promozioni sono vietate fino al 01/01/2027").contains("02/01/2027");

        // un articolo dei più fermi: 50% non regge il 10% di margine con costo 50 -> 45
        PropostaAssortimento f = RegoleAssortimento.sconto(articolo(20, 4, 0, "100.00", "50.00"), PRE_SALDI, P, S,
                true).proposta();
        assertThat(f.scontoPercento()).isEqualTo(45);
        assertThat(f.applicaDal()).isEqualTo(LocalDate.of(2027, 1, 2));
    }

    @Test
    void inOutletNonCiSonoSconti() {
        Decisione d = RegoleAssortimento.sconto(articolo(20, 4, 0, "100.00", "50.00"), LocalDate.of(2027, 3, 1), P, S,
                false);
        assertThat(d.esito()).isEqualTo(Esito.FUORI_FASE);
        assertThat(d.proposta()).isNull();
    }

    // ------------------------------------------------------------------ parametri

    @Test
    void iParametriDeiSaldiFuoriDaiLimitiSonoRifiutati() {
        assertThat(ParametriSaldi.predefiniti().scontoUltimaSettimana()).isEqualTo(70);
        // il tetto non può stare sotto lo sconto dei più fermi
        assertThatThrownBy(() -> new ParametriSaldi(30, 50, 15, 5, 10, 40, 70, 10, 0, 30, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        // quota oltre il 100%
        assertThatThrownBy(() -> new ParametriSaldi(30, 50, 101, 5, 10, 50, 70, 10, 0, 30, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        // fascia con minimo oltre il massimo
        assertThatThrownBy(() -> new ParametriSaldi(30, 50, 15, 5, 10, 50, 70, 10, 0, 30, new BigDecimal("200"),
                new BigDecimal("100"))).isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ dati di prova

    private static CalendarioStagioni.Periodo periodo() {
        return CalendarioStagioni.periodo("AI", SETTIMANA_1, 30).orElseThrow();
    }

    private static Articolo articolo(long giacenza, long venduto8, long venduto2, String listino, String costo) {
        return articolo("OUT-001", giacenza, venduto8, venduto2, listino, costo);
    }

    private static Articolo articolo(String sku, long giacenza, long venduto8, long venduto2, String listino,
                                     String costo) {
        return new Articolo("MI01", sku, "Giacca outdoor", "Outdoor", "AI", giacenza, venduto8, venduto2,
                new BigDecimal(listino), new BigDecimal(costo));
    }
}
