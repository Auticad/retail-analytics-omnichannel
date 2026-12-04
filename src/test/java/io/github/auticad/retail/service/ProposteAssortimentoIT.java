package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import io.github.auticad.retail.TestcontainersConfiguration;
import io.github.auticad.retail.dto.AnalisiOutlet;
import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.BilancioStagione;
import io.github.auticad.retail.dto.ConfrontoLiquidazione;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.dto.ReportProposte;
import io.github.auticad.retail.dto.StagioneCalendario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 12-bis, 12-ter e 12-quater su MySQL reale: le rotture e gli articoli lenti sono inseriti qui, uno per uno, con giacenze e
 * vendite note, e il motore deve ritrovarli e nient'altro. Ogni test gira in una transazione annullata alla fine: le
 * righe di prova non restano. Stesse proprietà di DatiGrezziIT, così il contesto si riusa.
 *
 * <p>Negozio MI01, rilevazione di lunedì 30/11/2026, vendite del 10/11 (dentro le 8 settimane, fuori dalle ultime 2:
 * gli articoli sono fermi) e, dove serve, del 24/11 (dentro le ultime 2). Calendario AI26: stagione piena fino al
 * 2/12, pre-saldi dal 3/12, saldi dal 2/1/2027 al 28/2/2027, outlet dall'1/3/2027. PE26 è già in outlet dal 1/9/2026.
 * Valutazione giovedì 3/12 (pre-saldi), sabato 5/12 (troppo tardi per il riordino AI) e, per i saldi, 2/1, 9/1 e
 * 22/2/2027 sulla stessa rilevazione.
 *
 * <p>Fase 12-quater: le vendite di MI01 precedenti la rilevazione sono cancellate (la transazione di prova le
 * ripristina) perché il margine di stagione somma le vendite realizzate, e quelle del generatore lo sporcherebbero.
 * Restano solo le righe di vendita piantate qui: importo 100 e costo 50 per pezzo.
 */
@SpringBootTest(properties = {
        "retail.generator.enabled=true",
        "retail.generator.start-date=2026-10-01",
        "retail.generator.end-date=2026-10-07",
        "retail.generator.scale=0.05",
        "retail.security.users.admin=test-admin-password",
        "retail.security.users.manager=test-manager-password",
        "retail.security.users.cassa=test-cassa-password",
        "retail.security.api-keys.powerbi=test-powerbi-key-0123456789abcdef0123",
        "retail.security.api-keys.n8n=test-n8n-key-0123456789abcdef0123456789"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@Transactional
class ProposteAssortimentoIT {

    static final LocalDate LUNEDI = LocalDate.of(2026, 11, 30);
    static final LocalDate GIOVEDI = LocalDate.of(2026, 12, 3);
    static final LocalDate SABATO = LocalDate.of(2026, 12, 5);
    static final LocalDate PRIMO_GIORNO_SALDI = LocalDate.of(2027, 1, 2);
    static final LocalDate SECONDA_SETTIMANA_SALDI = LocalDate.of(2027, 1, 9);
    static final LocalDate ULTIMA_SETTIMANA_SALDI = LocalDate.of(2027, 2, 22);
    static final LocalDate PRIMO_GIORNO_OUTLET = LocalDate.of(2027, 3, 1);
    static final LocalDate GIORNO_VENDITE = LocalDate.of(2026, 11, 10);
    static final LocalDate GIORNO_VENDITE_RECENTI = LocalDate.of(2026, 11, 24);

    @Autowired
    ProposteAssortimentoService service;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    long negozio;
    long categoria;
    long transazione;
    int progressivo;

    @BeforeEach
    void datiDiProva() {
        negozio = jdbc.queryForObject("SELECT id FROM store WHERE code = 'MI01'", Long.class);
        categoria = jdbc.queryForObject("SELECT MIN(id) FROM category", Long.class);
        jdbc.update("DELETE FROM sale WHERE store_id = ? AND sale_date < ?", negozio, LUNEDI);
        // da quel lunedì in poi nessun'altra rilevazione: le valutazioni del 2027 usano questa e nessuna più recente
        jdbc.update("DELETE FROM stock_snapshot WHERE snapshot_date >= ?", LUNEDI);
        jdbc.update("""
                INSERT INTO sales_transaction (store_id, channel, transaction_number, business_date, created_at,
                                               payment_method, status, source, units, total_amount)
                VALUES (?, 'STORE', 'TST-ASSORT-0001', ?, ?, 'CARD', 'COMPLETED', 'SHOP', 0, 0)""",
                negozio, GIORNO_VENDITE, GIORNO_VENDITE.atTime(12, 0));
        transazione = jdbc.queryForObject("SELECT id FROM sales_transaction WHERE transaction_number = "
                + "'TST-ASSORT-0001'", Long.class);

        // continuativo: una variante a zero che vende 2 a settimana, una quasi a zero
        long continuativo = articolo("TST-A", "CONTINUATIVO", "100.00", "50.00");
        variante(continuativo, "TST-A-M", "M", 0, 16);
        variante(continuativo, "TST-A-L", "L", 3, 16);
        // AI che gira: una variante a zero
        long aiCheGira = articolo("TST-B", "AI", "100.00", "50.00");
        variante(aiCheGira, "TST-B-M", "M", 0, 16);
        // AI lento (20 pezzi, 5 venduti in 8 settimane) con una variante a zero che vendeva: il riordino si sospende
        long aiLento = articolo("TST-C", "AI", "100.00", "50.00");
        variante(aiLento, "TST-C-S", "S", 12, 2);
        variante(aiLento, "TST-C-L", "L", 8, 0);
        variante(aiLento, "TST-C-XL", "XL", 0, 3);
        // PE26 in outlet (da settembre): una rottura e molta giacenza, ma solo dati storici
        long pe = articolo("TST-D", "PE", "100.00", "50.00");
        variante(pe, "TST-D-M", "M", 0, 16);
        variante(pe, "TST-D-L", "L", 30, 0);
        // AI lento ma con costo vicino al listino: nessuno sconto lascia il margine minimo
        long aiSenzaMargine = articolo("TST-E", "AI", "100.00", "95.00");
        variante(aiSenzaMargine, "TST-E-M", "M", 10, 0);
        // continuativo fermo: non si sconta mai
        long fermo = articolo("TST-F", "CONTINUATIVO", "100.00", "50.00");
        variante(fermo, "TST-F-M", "M", 40, 0);
    }

    // ------------------------------------------------------------------ giovedì 3/12: pre-saldi

    @Test
    void ilGiovedi3DicembreTrovaLeRotturePiantateESoloQuelle() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        assertThat(report.rilevazione()).isEqualTo(LUNEDI);
        assertThat(skus(report.riassortimenti())).containsExactly("TST-A-M", "TST-B-M", "TST-A-L");

        PropostaAssortimento zeroContinuativo = report.riassortimenti().get(0);
        assertThat(zeroContinuativo.quantitaDaOrdinare()).isEqualTo(14L);     // 2 a settimana per 3 + 4 settimane
        assertThat(zeroContinuativo.priorita().name()).isEqualTo("ALTA");
        assertThat(zeroContinuativo.stagione()).isEqualTo("CONTINUATIVO");
        assertThat(zeroContinuativo.taglia()).isEqualTo("M");
        assertThat(zeroContinuativo.fase()).isEqualTo("IN_STAGIONE");
        // AI il 3/12: 8 giorni di prezzo pieno dopo l'arrivo = 1,14 settimane, 16 * (1,14 + 3) / 8 = 8,3 -> 9
        PropostaAssortimento ai = report.riassortimenti().get(1);
        assertThat(ai.quantitaDaOrdinare()).isEqualTo(9L);
        assertThat(ai.fase()).isEqualTo("PRE_SALDI");
        assertThat(report.riassortimenti().get(2).quantitaDaOrdinare()).isEqualTo(11L);  // 14 meno 3 in giacenza
        assertThat(report.riassortimenti().get(2).priorita().name()).isEqualTo("MEDIA");
    }

    @Test
    void ilCalendarioDelGiovedi3DicembrePortaPe26InOutletEAi26InPreSaldi() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        assertThat(report.calendario().size()).isEqualTo(2);
        StagioneCalendario pe = report.calendario().get(0);
        assertThat(pe.stagione()).isEqualTo("PE");
        assertThat(pe.annata()).isEqualTo("PE26");
        assertThat(pe.fase()).isEqualTo("OUTLET");
        assertThat(pe.inizioSaldi()).isEqualTo(LocalDate.of(2026, 7, 4));
        assertThat(pe.fineSaldi()).isEqualTo(LocalDate.of(2026, 8, 31));
        assertThat(pe.giorniAllaFineStagionePiena()).isNull();

        StagioneCalendario ai = report.calendario().get(1);
        assertThat(ai.annata()).isEqualTo("AI26");
        assertThat(ai.fase()).isEqualTo("PRE_SALDI");
        assertThat(ai.inizioPreSaldi()).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(ai.inizioSaldi()).isEqualTo(PRIMO_GIORNO_SALDI);
        assertThat(ai.fineSaldi()).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(ai.giorniAllaFineStagionePiena()).isEqualTo(29L);
        assertThat(report.saldi().scontoIniziale()).isEqualTo(30);
        assertThat(report.parametri().giorniDivietoPromozioni()).isEqualTo(30);
    }

    @Test
    void inPreSaldiLoScontoEProgrammatoDalPrimoGiornoDeiSaldiEPe26ResteStorica() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        // niente 20% oggi (promozioni vietate): C parte al 30% il 2/1; E non ha margine in nessun caso
        assertThat(skus(report.sconti())).containsExactly("TST-C");
        PropostaAssortimento sconto = report.sconti().get(0);
        assertThat(sconto.fase()).isEqualTo("PRE_SALDI");
        assertThat(sconto.applicaDal()).isEqualTo(PRIMO_GIORNO_SALDI);
        assertThat(sconto.settimanaSaldi()).isEqualTo(1);
        assertThat(sconto.scontoPercento()).isEqualTo(30);
        assertThat(sconto.giacenza()).isEqualTo(20L);
        assertThat(sconto.vendutoUltime8Settimane()).isEqualTo(5L);
        assertThat(sconto.prezzoScontato()).isEqualByComparingTo("70.00");
        assertThat(sconto.margineDopoScontoPercento()).isEqualByComparingTo("40.0");
        assertThat(sconto.capitaleImmobilizzato()).isEqualByComparingTo("1000.00");
        assertThat(sconto.taglia()).isNull();

        // PE26 è in outlet: nessuna proposta, ma i dati storici ci sono (1 articolo, 30 pezzi, 16 venduti)
        assertThat(report.fuoriFinestra().size()).isEqualTo(1);
        assertThat(report.fuoriFinestra().get(0).stagione()).isEqualTo("PE");
        assertThat(report.fuoriFinestra().get(0).annata()).isEqualTo("PE26");
        assertThat(report.fuoriFinestra().get(0).fase()).isEqualTo("OUTLET");
        assertThat(report.fuoriFinestra().get(0).dal()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(report.fuoriFinestra().get(0).articoli()).isEqualTo(1L);
        assertThat(report.fuoriFinestra().get(0).giacenza()).isEqualTo(30L);
        assertThat(report.fuoriFinestra().get(0).vendutoUltime8Settimane()).isEqualTo(16L);
        assertThat(skus(report.riassortimenti())).doesNotContain("TST-D-M");
    }

    @Test
    void iTotaliContanoIRiordiniSospesiGliScontiEQuelliProgrammati() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        assertThat(report.riepilogo().riassortimenti()).isEqualTo(3L);
        assertThat(report.riepilogo().pezziDaOrdinare()).isEqualTo(34L);      // 14 + 9 + 11
        assertThat(report.riepilogo().sconti()).isEqualTo(1L);
        assertThat(report.riepilogo().scontiProgrammati()).isEqualTo(1L);
        assertThat(report.riepilogo().capitaleInSconto()).isEqualByComparingTo("1000.00");
        assertThat(report.riepilogo().riassortimentiSospesi()).isEqualTo(1L);   // TST-C-XL: articolo lento
        assertThat(report.riepilogo().riassortimentiTroppoTardi()).isZero();
        assertThat(report.riepilogo().scontiSenzaMargine()).isEqualTo(1L);      // TST-E
    }

    @Test
    void ilLimiteTagliaLElencoMaNonITotali() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, 2);

        assertThat(report.riassortimenti().size()).isEqualTo(2);
        assertThat(report.riepilogo().riassortimenti()).isEqualTo(3L);
    }

    @Test
    void ilFiltroAzioneSvuotaLAltroElenco() {
        ReportProposte soloSconti = service.proposte(GIOVEDI, null, null, AzioneAssortimento.SCONTO, null);
        assertThat(soloSconti.riassortimenti()).isEmpty();
        assertThat(skus(soloSconti.sconti())).containsExactly("TST-C");

        ReportProposte soloRiordini = service.proposte(GIOVEDI, null, null, AzioneAssortimento.RIASSORTIMENTO, null);
        assertThat(soloRiordini.sconti()).isEmpty();
        assertThat(soloRiordini.riassortimenti().size()).isEqualTo(3);
    }

    // ------------------------------------------------------------------ sabato 5/12

    @Test
    void dalCinqueDicembreIlRiordinoAiEEscluso() {
        ReportProposte report = service.proposte(SABATO, "MI01", null, null, null);

        assertThat(report.calendario().get(1).giorniAllaFineStagionePiena()).isEqualTo(27L);
        // restano i riordini del continuativo; B-M e C-XL (AI) arriverebbero con meno di una settimana di prezzo pieno
        assertThat(skus(report.riassortimenti())).containsExactly("TST-A-M", "TST-A-L");
        assertThat(report.riepilogo().riassortimentiTroppoTardi()).isEqualTo(2L);
        assertThat(report.riepilogo().riassortimentiSospesi()).isZero();
        // lo sconto programmato non dipende dal tempo di consegna
        assertThat(skus(report.sconti())).containsExactly("TST-C");
    }

    // ------------------------------------------------------------------ saldi

    @Test
    void ilPrimoGiornoDeiSaldiIPiuFermiRestanoEntroLaQuotaDelloStockEPartonoAl50() {
        saldiExtra();

        ReportProposte report = service.proposte(PRIMO_GIORNO_SALDI, "MI01", null, null, null);

        // stock AI di MI01: C 20 + E 10 + G 180 + H 10 + I 30 = 250 pezzi; il 15% sono 37. I (30 pezzi) è il più
        // fermo con più capitale e ci sta; H (10) porterebbe a 40 > 37: non entra. C ha costo 50: il 50% non
        // lascia il 10% di margine, quindi non entra e non consuma quota.
        assertThat(skus(report.sconti())).containsExactly("TST-I", "TST-C", "TST-H");
        PropostaAssortimento i = report.sconti().get(0);
        assertThat(i.scontoPercento()).isEqualTo(50);
        assertThat(i.prezzoScontato()).isEqualByComparingTo("50.00");
        assertThat(i.margineDopoScontoPercento()).isEqualByComparingTo("25.0");
        assertThat(i.fase()).isEqualTo("SALDI");
        assertThat(i.settimanaSaldi()).isEqualTo(1);
        assertThat(i.applicaDal()).isNull();
        assertThat(report.sconti().get(1).scontoPercento()).isEqualTo(30);
        assertThat(report.sconti().get(2).scontoPercento()).isEqualTo(30);
        assertThat(report.sconti().get(2).prezzoScontato()).isEqualByComparingTo("70.00");
        assertThat(report.sconti().get(2).margineDopoScontoPercento()).isEqualByComparingTo("75.0");
        assertThat(report.riepilogo().scontiProgrammati()).isZero();
        assertThat(report.riepilogo().scontiSenzaMargine()).isEqualTo(1L);     // TST-E

        // in saldi l'AI non si riordina: restano il continuativo e la PE27, partita il 1/1 (D-M: 16 venduti, giacenza
        // 0), senza "troppo tardi" né sospesi
        assertThat(skus(report.riassortimenti())).containsExactly("TST-A-M", "TST-D-M", "TST-A-L");
        assertThat(report.riepilogo().riassortimentiTroppoTardi()).isZero();
        assertThat(report.riepilogo().riassortimentiSospesi()).isZero();
        assertThat(report.calendario().get(1).fase()).isEqualTo("SALDI");
        assertThat(report.calendario().get(1).giorniAllaFineStagionePiena()).isNull();
    }

    @Test
    void laSecondaSettimanaLoScontoSaleDiCinquePuntiPerChiVendeEDiDieciPerChiEFermo() {
        saldiExtra();

        ReportProposte report = service.proposte(SECONDA_SETTIMANA_SALDI, "MI01", null, null, null);

        // C fermo: 30 + 10; H ha venduto negli ultimi 14 giorni: 30 + 5; I resta tra i più fermi, al tetto
        assertThat(skus(report.sconti())).containsExactly("TST-I", "TST-C", "TST-H");
        assertThat(report.sconti().get(0).scontoPercento()).isEqualTo(50);
        assertThat(report.sconti().get(1).scontoPercento()).isEqualTo(40);
        assertThat(report.sconti().get(1).prezzoScontato()).isEqualByComparingTo("60.00");
        assertThat(report.sconti().get(1).margineDopoScontoPercento()).isEqualByComparingTo("20.0");
        assertThat(report.sconti().get(2).scontoPercento()).isEqualTo(35);
        assertThat(report.sconti().get(2).settimanaSaldi()).isEqualTo(2);
    }

    @Test
    void nellUltimaSettimanaGliArticoliFermiVannoAl70AncheSottoCostoEChiVendeRestaAlTetto() {
        saldiExtra();

        ReportProposte report = service.proposte(ULTIMA_SETTIMANA_SALDI, "MI01", null, null, null);

        // capitale: I 1200, C 1000, E 950, H 400
        assertThat(skus(report.sconti())).containsExactly("TST-I", "TST-C", "TST-E", "TST-H");
        PropostaAssortimento i = report.sconti().get(0);
        assertThat(i.scontoPercento()).isEqualTo(70);
        assertThat(i.prezzoScontato()).isEqualByComparingTo("30.00");
        assertThat(i.margineDopoScontoPercento()).isEqualByComparingTo("-25.0");
        assertThat(i.settimanaSaldi()).isEqualTo(8);
        assertThat(report.sconti().get(1).scontoPercento()).isEqualTo(70);
        // E (costo 95): nell'ultima settimana la liquidazione non guarda il margine, quindi esce dai "senza margine"
        assertThat(report.sconti().get(2).scontoPercento()).isEqualTo(70);
        assertThat(report.sconti().get(2).margineDopoScontoPercento()).isEqualByComparingTo("-68.4");
        assertThat(report.sconti().get(3).scontoPercento()).isEqualTo(50);    // H vende ancora: tetto
        assertThat(report.riepilogo().scontiSenzaMargine()).isZero();
    }

    @Test
    void dallUnoMarzoAi26EInOutletPe27RipartePrezzoPienoENessunoScontoEProposto() {
        ReportProposte report = service.proposte(PRIMO_GIORNO_OUTLET, "MI01", null, null, null);

        assertThat(report.calendario().get(0).fase()).isEqualTo("IN_STAGIONE");
        assertThat(report.calendario().get(0).annata()).isEqualTo("PE27");
        assertThat(report.calendario().get(1).fase()).isEqualTo("OUTLET");
        assertThat(report.sconti()).isEmpty();
        // la PE27 si riordina a prezzo pieno (D-M: 16 venduti, giacenza 0), l'AI26 no
        assertThat(skus(report.riassortimenti())).containsExactly("TST-A-M", "TST-D-M", "TST-A-L");

        assertThat(report.fuoriFinestra().size()).isEqualTo(1);
        assertThat(report.fuoriFinestra().get(0).stagione()).isEqualTo("AI");
        assertThat(report.fuoriFinestra().get(0).annata()).isEqualTo("AI26");
        assertThat(report.fuoriFinestra().get(0).dal()).isEqualTo(PRIMO_GIORNO_OUTLET);
        assertThat(report.fuoriFinestra().get(0).articoli()).isEqualTo(3L);      // B, C, E
        assertThat(report.fuoriFinestra().get(0).giacenza()).isEqualTo(30L);     // C 20 + E 10
        assertThat(report.fuoriFinestra().get(0).vendutoUltime8Settimane()).isEqualTo(21L);   // B 16 + C 5
    }

    // ------------------------------------------------------------------ fase 12-quater: margine di stagione e outlet

    @Test
    void ilBilancioDiStagioneDelGiovedi3DicembreSommaVenditeRealizzateEResiduoAiPrezziProposti() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        assertThat(report.bilanci().size()).isEqualTo(2);
        // PE26 in outlet: vendite D-M 16 pezzi (1600 di importo, 800 di costo), residuo D-L 30 pezzi a listino
        BilancioStagione pe = report.bilanci().get(0);
        assertThat(pe.stagione()).isEqualTo("PE");
        assertThat(pe.annata()).isEqualTo("PE26");
        assertThat(pe.fase()).isEqualTo("OUTLET");
        assertThat(pe.fatturatoRealizzato()).isEqualByComparingTo("1600.00");
        assertThat(pe.costoRealizzato()).isEqualByComparingTo("800.00");
        assertThat(pe.pezziInGiacenza()).isEqualTo(30L);
        assertThat(pe.capitaleResiduo()).isEqualByComparingTo("1500.00");
        assertThat(pe.ricavoAttesoResiduo()).isEqualByComparingTo("3000.00");
        assertThat(pe.margineStagione()).isEqualByComparingTo("100.0");

        // AI26 in pre-saldi: vendite B 16 e C 5 (2100 e 1050); residuo C 20 al 30% (1400) ed E 10 a listino (1000):
        // (2100 + 1400 + 1000 - 1050 - 1000 - 950) / (1050 + 1000 + 950) = 1500 / 3000
        BilancioStagione ai = report.bilanci().get(1);
        assertThat(ai.annata()).isEqualTo("AI26");
        assertThat(ai.fase()).isEqualTo("PRE_SALDI");
        assertThat(ai.negozio()).isEqualTo("MI01");
        assertThat(ai.fatturatoRealizzato()).isEqualByComparingTo("2100.00");
        assertThat(ai.costoRealizzato()).isEqualByComparingTo("1050.00");
        assertThat(ai.margineRealizzato()).isEqualByComparingTo("100.0");
        assertThat(ai.pezziInGiacenza()).isEqualTo(30L);
        assertThat(ai.capitaleResiduo()).isEqualByComparingTo("1950.00");
        assertThat(ai.ricavoAttesoResiduo()).isEqualByComparingTo("2400.00");
        assertThat(ai.margineStagione()).isEqualByComparingTo("50.0");
        assertThat(ai.margineDiManovra()).isEqualByComparingTo("1500.00");
        assertThat(ai.sottoSoglia()).isFalse();
        assertThat(ai.scontiRidotti()).isZero();
    }

    @Test
    void ilResiduoDiAi26SiProiettaAlRitmoDelleOttoSettimaneFinoAllUltimoGiornoDeiSaldi() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        // dalla rilevazione (30/11) al 28/2 sono 90 giorni: C vende 5 in 8 settimane, 5 * 90 / 56 = 8 pezzi, ne restano
        // 12; E non vende, ne restano 10. Residuo 22 su 30 pezzi
        AnalisiOutlet ai = report.outlet().get(1);
        assertThat(ai.annata()).isEqualTo("AI26");
        assertThat(ai.base()).isEqualTo("PROIEZIONE");
        assertThat(ai.scontoOutletPercento()).isEqualTo(50);
        assertThat(ai.pezziStagione()).isEqualTo(30L);
        assertThat(ai.pezziResiduo()).isEqualTo(22L);
        assertThat(ai.quotaResiduoPercento()).isEqualByComparingTo("73.3");
        assertThat(ai.articoliInResiduo()).isEqualTo(2L);
        assertThat(ai.capitaleAlCosto()).isEqualByComparingTo("1550.00");          // 12 * 50 + 10 * 95
        assertThat(ai.ricavoAtteso()).isEqualByComparingTo("1100.00");             // 22 * 50
        assertThat(ai.utilePerditaVsCosto()).isEqualByComparingTo("-450.00");
        assertThat(ai.margineSenzaOutlet()).isEqualByComparingTo("50.0");
        // ricavo 2100 + 8 * 70 + 12 * 50 + 10 * 50 = 3760 contro costo 3000
        assertThat(ai.margineConOutlet()).isEqualByComparingTo("25.3");
        assertThat(ai.impattoMarginePunti()).isEqualByComparingTo("-24.7");
        assertThat(ai.margineConOutletSottoSoglia()).isFalse();
    }

    @Test
    void inOutletIlResiduoESempreLaGiacenzaRealeEIlRicavoEAlCinquantaPerCento() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        AnalisiOutlet pe = report.outlet().get(0);
        assertThat(pe.annata()).isEqualTo("PE26");
        assertThat(pe.base()).isEqualTo("RESIDUO_REALE");
        assertThat(pe.pezziResiduo()).isEqualTo(30L);
        assertThat(pe.quotaResiduoPercento()).isEqualByComparingTo("100.0");
        assertThat(pe.capitaleAlCosto()).isEqualByComparingTo("1500.00");
        assertThat(pe.ricavoAtteso()).isEqualByComparingTo("1500.00");
        assertThat(pe.utilePerditaVsCosto()).isEqualByComparingTo("0.00");
        // con l'outlet: (1600 + 1500 - 800 - 1500) / 2300 = 34,8 contro 100,0 a listino
        assertThat(pe.margineSenzaOutlet()).isEqualByComparingTo("100.0");
        assertThat(pe.margineConOutlet()).isEqualByComparingTo("34.8");
        assertThat(pe.impattoMarginePunti()).isEqualByComparingTo("-65.2");
    }

    @Test
    void ilConfrontoFraLiquidazioneAl70EOutletAl50RiguardaGliArticoliLentiEFermi() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        // C (capitale 1000) ed E (950): lenti e senza vendite da 2 settimane
        assertThat(report.riepilogo().confrontiLiquidazione()).isEqualTo(2L);
        assertThat(report.liquidazioni().stream().map(ConfrontoLiquidazione::sku).toList())
                .containsExactly("TST-C", "TST-E");
        ConfrontoLiquidazione c = report.liquidazioni().get(0);
        assertThat(c.pezzi()).isEqualTo(20L);
        assertThat(c.prezzoLiquidazione()).isEqualByComparingTo("30.00");
        assertThat(c.prezzoOutlet()).isEqualByComparingTo("50.00");
        assertThat(c.ricavoLiquidazione()).isEqualByComparingTo("600.00");
        assertThat(c.ricavoOutlet()).isEqualByComparingTo("1000.00");
        assertThat(c.differenzaOutletMenoLiquidazione()).isEqualByComparingTo("400.00");
        assertThat(c.margineLiquidazionePercento()).isEqualByComparingTo("-40.0");
        assertThat(c.margineOutletPercento()).isEqualByComparingTo("0.0");
        assertThat(c.quotaOutletDiPareggio()).isEqualByComparingTo("60.0");
        ConfrontoLiquidazione e = report.liquidazioni().get(1);
        assertThat(e.margineLiquidazionePercento()).isEqualByComparingTo("-68.4");
        assertThat(e.margineOutletPercento()).isEqualByComparingTo("-47.4");
    }

    @Test
    void nellUltimaSettimanaIlBilancioRiportaLaPerditaDelleLiquidazioniEIlMargineResta() {
        saldiExtra();

        ReportProposte report = service.proposte(ULTIMA_SETTIMANA_SALDI, "MI01", null, null, null);

        // vendite AI: B 16 + C 5 + G 90 + H 1 pezzi = 11200 di importo e 5600 di costo; residuo C 20, E 10, G 180,
        // H 10, I 30 (250 pezzi, costo 10750); ricavo C, E, I al 70% (600 + 300 + 900), H al 50% (500), G a listino (18000)
        BilancioStagione ai = bilancio(report, "AI26");
        assertThat(ai.fase()).isEqualTo("SALDI");
        assertThat(ai.pezziInGiacenza()).isEqualTo(250L);
        assertThat(ai.capitaleResiduo()).isEqualByComparingTo("10750.00");
        assertThat(ai.ricavoAttesoResiduo()).isEqualByComparingTo("20300.00");
        assertThat(ai.margineStagione()).isEqualByComparingTo("92.7");
        assertThat(ai.scontiRidotti()).isZero();
        // perdita sotto costo delle liquidazioni: I 30 * 10 + C 20 * 20 + E 10 * 65
        assertThat(ai.perditaLiquidazioni()).isEqualByComparingTo("1350.00");

        // residuo proiettato: C 12, E 10, G 36 (180 - 90 * 90 / 56 = 144), H 9, I 30 = 97 pezzi su 250
        AnalisiOutlet outlet = outlet(report, "AI26");
        assertThat(outlet.pezziResiduo()).isEqualTo(97L);
        assertThat(outlet.quotaResiduoPercento()).isEqualByComparingTo("38.8");
        assertThat(outlet.articoliInResiduo()).isEqualTo(5L);
        assertThat(outlet.capitaleAlCosto()).isEqualByComparingTo("4550.00");
        assertThat(outlet.ricavoAtteso()).isEqualByComparingTo("4850.00");
        assertThat(outlet.utilePerditaVsCosto()).isEqualByComparingTo("300.00");
        assertThat(outlet.margineConOutlet()).isEqualByComparingTo("88.0");
        assertThat(outlet.impattoMarginePunti()).isEqualByComparingTo("-4.7");

        // fermi in fascia: I (1200), C (1000), E (950); H ha venduto negli ultimi 14 giorni
        assertThat(report.liquidazioni().stream().map(ConfrontoLiquidazione::sku).toList())
                .containsExactly("TST-I", "TST-C", "TST-E");
    }

    @Test
    void dopoIlPrimoMeseSeIlMargineDiStagioneScendeSottoZeroGliScontiSiRiducono() {
        // Z: 100 pezzi di costo 98 su listino 100, mai venduti. Il 15/2 (giorno 44, settima settimana) C, E e Z sono
        // al tetto del 50%: prezzi 50, 50, 50. Ricavo 2100 + 1000 + 500 + 5000 = 8600 contro costo 1050 + 1000 + 950 +
        // 9800 = 12800: -32,8%. Il vincolo riduce di 5 punti alla volta lo sconto dell'articolo col margine unitario
        // più basso: Z (-49%), poi E (-47,4%), poi di nuovo Z, e così via. Ogni scalino di Z vale 500 euro, uno di E
        // 50: servono 4200 euro e li raggiunge l'ottavo scalino di Z, dopo sette di E. Z va al 10% (prezzo 90), E al
        // 15% (prezzo 85); C, a margine unitario zero, non si tocca. Ricavo 2100 + 1000 + 850 + 9000 = 12950 contro 12800
        long z = articolo("TST-Z", "AI", "100.00", "98.00");
        variante(z, "TST-Z-M", "M", 100, 0);

        ReportProposte report = service.proposte(LocalDate.of(2027, 2, 15), "MI01", null, null, null);

        BilancioStagione ai = bilancio(report, "AI26");
        assertThat(ai.fase()).isEqualTo("SALDI");
        assertThat(ai.scontiRidotti()).isEqualTo(2);
        assertThat(ai.sottoSoglia()).isFalse();
        assertThat(ai.margineStagione()).isEqualByComparingTo("1.2");
        assertThat(ai.margineDiManovra()).isEqualByComparingTo("150.00");
        assertThat(ai.perditaLiquidazioni()).isEqualByComparingTo("0.00");
        assertThat(report.riepilogo().scontiRidottiPerMargineStagione()).isEqualTo(2L);

        PropostaAssortimento zeta = proposta(report, "TST-Z");
        assertThat(zeta.scontoPercento()).isEqualTo(10);
        assertThat(zeta.prezzoScontato()).isEqualByComparingTo("90.00");
        assertThat(zeta.margineDopoScontoPercento()).isEqualByComparingTo("-8.2");
        assertThat(zeta.motivo()).contains("Sconto ridotto dal 50% al 10%");
        PropostaAssortimento e = proposta(report, "TST-E");
        assertThat(e.scontoPercento()).isEqualTo(15);
        assertThat(e.prezzoScontato()).isEqualByComparingTo("85.00");
        assertThat(proposta(report, "TST-C").scontoPercento()).isEqualTo(50);
        assertThat(proposta(report, "TST-C").motivo()).doesNotContain("ridotto dal");
    }

    @Test
    void nelPrimoMeseIlVincoloDiStagioneNonSiApplica() {
        long z = articolo("TST-Z", "AI", "100.00", "98.00");
        variante(z, "TST-Z-M", "M", 100, 0);

        ReportProposte report = service.proposte(SECONDA_SETTIMANA_SALDI, "MI01", null, null, null);

        // vale il margine minimo del 10% sul singolo articolo: Z (costo 98) non ha sconto possibile e non è tra le proposte
        assertThat(skus(report.sconti())).doesNotContain("TST-Z");
        assertThat(bilancio(report, "AI26").scontiRidotti()).isZero();
    }


    // ------------------------------------------------------------------ filtri e errori

    @Test
    void unNegozioSenzaRigheDaUnReportVuotoENegozioOCategoriaSconosciutiSonoErrori() {
        ReportProposte altroNegozio = service.proposte(GIOVEDI, "MI02", null, null, null);
        assertThat(altroNegozio.riassortimenti()).isEmpty();
        assertThat(altroNegozio.sconti()).isEmpty();

        assertThatThrownBy(() -> service.proposte(GIOVEDI, "ZZ99", null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.proposte(GIOVEDI, null, "Categoria inesistente", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.proposte(LocalDate.of(2020, 1, 1), null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ API e ruoli

    @Test
    void ilManagerLeggeLeProposteLaCassaNo() throws Exception {
        mvc.perform(get("/api/v1/assortimento/proposte").param("data", "2026-12-03").param("negozio", "MI01")
                        .with(user("manager").roles("MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rilevazione").value("2026-11-30"))
                .andExpect(jsonPath("$.riassortimenti[0].sku").value("TST-A-M"))
                .andExpect(jsonPath("$.riassortimenti[0].quantitaDaOrdinare").value(14))
                .andExpect(jsonPath("$.sconti[0].scontoPercento").value(30))
                .andExpect(jsonPath("$.sconti[0].fase").value("PRE_SALDI"))
                .andExpect(jsonPath("$.sconti[0].applicaDal").value("2027-01-02"))
                .andExpect(jsonPath("$.calendario[1].annata").value("AI26"))
                .andExpect(jsonPath("$.calendario[1].fase").value("PRE_SALDI"))
                .andExpect(jsonPath("$.bilanci[1].annata").value("AI26"))
                .andExpect(jsonPath("$.bilanci[1].pezziInGiacenza").value(30))
                .andExpect(jsonPath("$.outlet[1].pezziResiduo").value(22))
                .andExpect(jsonPath("$.outlet[1].base").value("PROIEZIONE"))
                .andExpect(jsonPath("$.liquidazioni[0].sku").value("TST-C"))
                .andExpect(jsonPath("$.riepilogo.confrontiLiquidazione").value(2));

        mvc.perform(get("/api/v1/assortimento/proposte").with(user("cassa").roles("CASSA")))
                .andExpect(status().isForbidden());
    }

    @Test
    void parametriNonValidiDannoQuattrocento() throws Exception {
        mvc.perform(get("/api/v1/assortimento/proposte").param("data", "2026-12-03").param("negozio", "ZZ99")
                        .with(user("manager").roles("MANAGER")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/assortimento/proposte").param("azione", "REGALA")
                        .with(user("manager").roles("MANAGER")))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ inserimenti

    private long articolo(String sku, String stagione, String listino, String costo) {
        jdbc.update("INSERT INTO product (sku, name, category_id, list_price, unit_cost, season, status) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'ATTIVO')", sku, "Articolo " + sku, categoria, listino, costo, stagione);
        return jdbc.queryForObject("SELECT id FROM product WHERE sku = ?", Long.class, sku);
    }

    /** Una variante con la giacenza del lunedì e le vendite del 10/11 (un solo pezzo per riga di vendita). */
    private void variante(long prodotto, String sku, String taglia, int giacenza, int venduti) {
        variante(prodotto, sku, taglia, giacenza, venduti, 0);
    }

    /** Come sopra, più un pezzo venduto il 24/11 per ognuno di {@code recenti} (dentro le ultime 2 settimane). */
    private void variante(long prodotto, String sku, String taglia, int giacenza, int venduti, int recenti) {
        progressivo++;
        String ean = String.format("29999%08d", progressivo);
        jdbc.update("INSERT INTO product_variant (product_id, sku, ean, size_label, color) VALUES (?, ?, ?, ?, 'Nero')",
                prodotto, sku, ean, taglia);
        long variante = jdbc.queryForObject("SELECT id FROM product_variant WHERE sku = ?", Long.class, sku);
        jdbc.update("INSERT INTO stock_snapshot (snapshot_date, store_id, variant_id, on_hand) VALUES (?, ?, ?, ?)",
                LUNEDI, negozio, variante, giacenza);
        if (venduti > 0) {
            jdbc.update("""
                    INSERT INTO sale (sale_date, store_id, product_id, quantity, unit_price, amount, cost_amount,
                                      transaction_id, variant_id, list_price, discount_amount)
                    VALUES (?, ?, ?, ?, 100.00, ?, ?, ?, ?, 100.00, 0)""",
                    GIORNO_VENDITE, negozio, prodotto, venduti, 100.00 * venduti, 50.00 * venduti, transazione,
                    variante);
        }
        if (recenti > 0) {
            jdbc.update("""
                    INSERT INTO sale (sale_date, store_id, product_id, quantity, unit_price, amount, cost_amount,
                                      transaction_id, variant_id, list_price, discount_amount)
                    VALUES (?, ?, ?, ?, 100.00, ?, ?, ?, ?, 100.00, 0)""",
                    GIORNO_VENDITE_RECENTI, negozio, prodotto, recenti, 100.00 * recenti, 50.00 * recenti, transazione,
                    variante);
        }
    }

    /**
     * Articoli in più per i saldi, tutti AI: G vende bene (180 pezzi in giacenza, 90 venduti: non è lento) e fa
     * crescere lo stock della stagione; H ha 10 pezzi e un pezzo venduto negli ultimi 14 giorni; I ha 30 pezzi e
     * nessuna vendita; costo 40 su listino 100, cioè il 50% lascia il 25% di margine.
     */
    private void saldiExtra() {
        long g = articolo("TST-G", "AI", "100.00", "40.00");
        variante(g, "TST-G-M", "M", 180, 90);
        long h = articolo("TST-H", "AI", "100.00", "40.00");
        variante(h, "TST-H-M", "M", 10, 0, 1);
        long i = articolo("TST-I", "AI", "100.00", "40.00");
        variante(i, "TST-I-M", "M", 30, 0);
    }

    /** Il bilancio di una annata (dal 1/1/2027 la PE è la PE27 in stagione e non compare più: l'AI26 è l'unico). */
    private static BilancioStagione bilancio(ReportProposte report, String annata) {
        return report.bilanci().stream().filter(b -> b.annata().equals(annata)).findFirst().orElseThrow();
    }

    private static AnalisiOutlet outlet(ReportProposte report, String annata) {
        return report.outlet().stream().filter(o -> o.annata().equals(annata)).findFirst().orElseThrow();
    }

    private static PropostaAssortimento proposta(ReportProposte report, String sku) {
        return report.sconti().stream().filter(p -> p.sku().equals(sku)).findFirst().orElseThrow();
    }

    private static List<String> skus(List<PropostaAssortimento> proposte) {
        return proposte.stream().map(PropostaAssortimento::sku).toList();
    }
}
