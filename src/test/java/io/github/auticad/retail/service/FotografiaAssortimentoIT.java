package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import io.github.auticad.retail.TestcontainersConfiguration;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.dto.ReportProposte;
import io.github.auticad.retail.generator.DatiAssortimento;
import io.github.auticad.retail.generator.GiacenzeAggiornate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/**
 * Fase 16 su MySQL reale: la fotografia giornaliera delle proposte di assortimento e del margine di stagione, e le
 * viste per Power BI. Le giacenze sono calcolate qui (l'avvio automatico è spento, così nessun thread cambia i dati
 * durante le verifiche).
 */
@SpringBootTest(properties = {
        "retail.generator.enabled=true",
        "retail.generator.start-date=2026-10-01",
        "retail.generator.end-date=2026-10-31",
        "retail.generator.scale=0.05",
        "retail.assortimento.enabled=false"
})
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class FotografiaAssortimentoIT {

    static final LocalDate LUNEDI = LocalDate.of(2026, 11, 2);
    static final LocalDate PRIMO_GIORNO_SALDI = LocalDate.of(2027, 1, 2);

    @Autowired
    JdbcClient jdbc;

    @Autowired
    Clock clock;

    @Autowired
    FotografiaAssortimento fotografia;

    @Autowired
    ProposteAssortimentoService proposte;

    @BeforeEach
    void preparaGiacenzeESvuota() {
        jdbc.sql("DELETE FROM stock_snapshot").update();
        new DatiAssortimento(jdbc, clock, true, 2).aggiorna(LUNEDI);
        jdbc.sql("DELETE FROM assortment_proposal").update();
        jdbc.sql("DELETE FROM season_balance").update();
    }

    @Test
    void leCifreSalvateSonoQuelleDelMotoreSenzaIlLimiteDiCentoRighe() {
        ReportProposte atteso = proposte.completo(PRIMO_GIORNO_SALDI);
        // il caso deve superare il limite degli elenchi, altrimenti la prova non dice nulla
        assertThat(atteso.riepilogo().sconti()).isGreaterThan(ProposteAssortimentoService.LIMITE_MASSIMO);
        assertThat(atteso.sconti()).hasSize((int) atteso.riepilogo().sconti());

        fotografia.fotografa(PRIMO_GIORNO_SALDI);

        assertThat(conta("assortment_proposal WHERE action = 'SCONTO'")).isEqualTo(atteso.riepilogo().sconti());
        assertThat(conta("assortment_proposal WHERE action = 'RIASSORTIMENTO'"))
                .isEqualTo(atteso.riepilogo().riassortimenti());
        BigDecimal capitale = jdbc.sql("SELECT SUM(tied_capital) FROM assortment_proposal WHERE action = 'SCONTO'")
                .query(BigDecimal.class).single();
        assertThat(capitale).isEqualByComparingTo(atteso.riepilogo().capitaleInSconto());
        assertThat(conta("season_balance")).isEqualTo(atteso.bilanci().size());
        assertThat(conta("season_balance WHERE outlet_basis IS NOT NULL")).isEqualTo(atteso.outlet().size());

        PropostaAssortimento primo = atteso.sconti().getFirst();
        Integer sconto = jdbc.sql("""
                        SELECT a.discount_percent FROM assortment_proposal a JOIN store s ON s.id = a.store_id
                        WHERE a.action = 'SCONTO' AND s.code = :negozio AND a.sku = :sku""")
                .param("negozio", primo.negozio()).param("sku", primo.sku()).query(Integer.class).single();
        assertThat(sconto).isEqualTo(primo.scontoPercento());
    }

    @Test
    void ripetereLoStessoGiornoSostituisceSenzaDoppioni() {
        fotografia.fotografa(LUNEDI);
        long proposteSalvate = conta("assortment_proposal");
        long bilanciSalvati = conta("season_balance");
        assertThat(proposteSalvate).isPositive();

        fotografia.fotografa(LUNEDI);

        assertThat(conta("assortment_proposal")).isEqualTo(proposteSalvate);
        assertThat(conta("season_balance")).isEqualTo(bilanciSalvati);
    }

    @Test
    void leFotografiePiuVecchieDiNovantaGiorniVengonoTolte() {
        fotografia.fotografa(LUNEDI);

        fotografia.fotografa(LUNEDI.plusDays(90));
        assertThat(conta("assortment_proposal WHERE snapshot_date = '2026-11-02'")).isPositive();

        fotografia.fotografa(LUNEDI.plusDays(91));
        assertThat(conta("assortment_proposal WHERE snapshot_date = '2026-11-02'")).isZero();
        assertThat(conta("season_balance WHERE snapshot_date = '2026-11-02'")).isZero();
    }

    @Test
    void senzaRilevazioniNonScriveENonFallisce() {
        FotografiaAssortimento.Esito esito = fotografia.fotografa(LocalDate.of(2020, 1, 1));

        assertThat(esito.proposte()).isZero();
        assertThat(conta("assortment_proposal")).isZero();
    }

    @Test
    void ilCalcoloDelleGiacenzeAvvisaQuandoHaFinito() {
        List<Object> eventi = new ArrayList<>();
        DatiAssortimento dati = new DatiAssortimento(jdbc, clock, true, 2, eventi::add);

        dati.ogniMattina();

        assertThat(eventi).containsExactly(new GiacenzeAggiornate(LocalDate.now(clock)));
    }

    @Test
    void leVisteNonPerdonoRigheESiColleganoAlleDimensioni() {
        fotografia.fotografa(PRIMO_GIORNO_SALDI);

        assertThat(conta("v_fact_assortment")).isEqualTo(conta("assortment_proposal"));
        assertThat(conta("v_fact_season_balance")).isEqualTo(conta("season_balance"));
        assertThat(conta("v_fact_stock")).isEqualTo(conta("stock_snapshot")).isPositive();
        assertThat(conta("v_fact_return")).isEqualTo(conta("sales_return"));
        assertThat(conta("v_fact_forecast")).isEqualTo(conta("forecast"));
        for (String vista : List.of("v_fact_assortment", "v_fact_season_balance", "v_fact_stock", "v_fact_return")) {
            assertThat(conta(vista + " f LEFT JOIN v_dim_date d ON d.date_key = f.date_key "
                    + "LEFT JOIN v_dim_store s ON s.store_key = f.store_key "
                    + "WHERE d.date_key IS NULL OR s.store_key IS NULL")).as(vista).isZero();
        }
        assertThat(conta("v_fact_assortment f LEFT JOIN v_dim_product p ON p.product_key = f.product_key "
                + "WHERE p.product_key IS NULL")).isZero();
    }

    private long conta(String daDove) {
        return jdbc.sql("SELECT COUNT(*) FROM " + daDove).query(Long.class).single();
    }
}
