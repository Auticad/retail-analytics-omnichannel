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
import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.dto.ReportProposte;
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
 * Fase 12-bis su MySQL reale: le rotture e gli articoli lenti sono inseriti qui, uno per uno, con giacenze e
 * vendite note, e il motore deve ritrovarli e nient'altro. Ogni test gira in una transazione annullata alla
 * fine: le righe di prova non restano. Stesse proprietà di DatiGrezziIT, così il contesto si riusa.
 *
 * <p>Negozio MI01, rilevazione di lunedì 30/11/2026, vendite del 10/11 (dentro le 8 settimane). Valutazione
 * giovedì 3/12 (AI e continuativo gestiti, 28 giorni alla fine di AI) o venerdì 4/12 (27 giorni).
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
    static final LocalDate VENERDI = LocalDate.of(2026, 12, 4);
    static final LocalDate GIORNO_VENDITE = LocalDate.of(2026, 11, 10);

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
        jdbc.update("DELETE FROM stock_snapshot WHERE snapshot_date = ?", LUNEDI);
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
        // PE fuori finestra: una rottura e molta giacenza, ma solo dati storici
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

    // ------------------------------------------------------------------ giovedì 3/12

    @Test
    void ilGiovedi3DicembreTrovaLeRotturePiantateESoloQuelle() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        assertThat(report.rilevazione()).isEqualTo(LUNEDI);
        assertThat(report.stagioniGestite()).containsExactly("AI", "CONTINUATIVO");
        assertThat(report.giorniAllaFineStagione()).isEqualTo(28L);
        assertThat(skus(report.riassortimenti())).containsExactly("TST-A-M", "TST-B-M", "TST-A-L");

        PropostaAssortimento zeroContinuativo = report.riassortimenti().get(0);
        assertThat(zeroContinuativo.quantitaDaOrdinare()).isEqualTo(14L);     // 2 a settimana per 3 + 4 settimane
        assertThat(zeroContinuativo.priorita().name()).isEqualTo("ALTA");
        assertThat(zeroContinuativo.stagione()).isEqualTo("CONTINUATIVO");
        assertThat(zeroContinuativo.taglia()).isEqualTo("M");
        assertThat(report.riassortimenti().get(1).quantitaDaOrdinare()).isEqualTo(8L);   // AI: 1 settimana dopo l'arrivo
        assertThat(report.riassortimenti().get(2).quantitaDaOrdinare()).isEqualTo(11L);  // 14 meno 3 in giacenza
        assertThat(report.riassortimenti().get(2).priorita().name()).isEqualTo("MEDIA");
    }

    @Test
    void sconteAlSoloArticoloAiLentoELeAltreStagioniRestanoStoriche() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        assertThat(skus(report.sconti())).containsExactly("TST-C");
        PropostaAssortimento sconto = report.sconti().get(0);
        assertThat(sconto.scontoPercento()).isEqualTo(20);
        assertThat(sconto.giacenza()).isEqualTo(20L);
        assertThat(sconto.vendutoUltime8Settimane()).isEqualTo(5L);
        assertThat(sconto.prezzoScontato()).isEqualByComparingTo("80.00");
        assertThat(sconto.capitaleImmobilizzato()).isEqualByComparingTo("1000.00");
        assertThat(sconto.taglia()).isNull();

        // PE è fuori finestra: nessuna proposta, ma i dati storici ci sono (1 articolo, 30 pezzi, 16 venduti)
        assertThat(report.fuoriFinestra().size()).isEqualTo(1);
        assertThat(report.fuoriFinestra().get(0).stagione()).isEqualTo("PE");
        assertThat(report.fuoriFinestra().get(0).articoli()).isEqualTo(1L);
        assertThat(report.fuoriFinestra().get(0).giacenza()).isEqualTo(30L);
        assertThat(report.fuoriFinestra().get(0).vendutoUltime8Settimane()).isEqualTo(16L);
        assertThat(skus(report.riassortimenti())).doesNotContain("TST-D-M");
    }

    @Test
    void iTotaliContanoIRiordiniSospesiEGliSconti() {
        ReportProposte report = service.proposte(GIOVEDI, "MI01", null, null, null);

        assertThat(report.riepilogo().riassortimenti()).isEqualTo(3L);
        assertThat(report.riepilogo().pezziDaOrdinare()).isEqualTo(33L);      // 14 + 8 + 11
        assertThat(report.riepilogo().sconti()).isEqualTo(1L);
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

    // ------------------------------------------------------------------ venerdì 4/12

    @Test
    void dalQuattroDicembreIlRiordinoAiEEscluso() {
        ReportProposte report = service.proposte(VENERDI, "MI01", null, null, null);

        assertThat(report.giorniAllaFineStagione()).isEqualTo(27L);
        // restano i riordini del continuativo; B-M e C-XL (AI) arriverebbero con meno di una settimana di stagione
        assertThat(skus(report.riassortimenti())).containsExactly("TST-A-M", "TST-A-L");
        assertThat(report.riepilogo().riassortimentiTroppoTardi()).isEqualTo(2L);
        assertThat(report.riepilogo().riassortimentiSospesi()).isZero();
        // lo sconto non dipende dal tempo di consegna
        assertThat(skus(report.sconti())).containsExactly("TST-C");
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
                .andExpect(jsonPath("$.sconti[0].scontoPercento").value(20));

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
    }

    private static List<String> skus(List<PropostaAssortimento> proposte) {
        return proposte.stream().map(PropostaAssortimento::sku).toList();
    }
}
