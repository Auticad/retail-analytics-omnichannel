package io.github.auticad.retail.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;

import io.github.auticad.retail.TestcontainersConfiguration;
import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.service.AssortimentoService;
import io.github.auticad.retail.service.AssortimentoService.ReportGiacenze;
import io.github.auticad.retail.service.AssortimentoService.ReportResi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/**
 * Fase 11-bis su MySQL reale: giacenze e resi calcolati dalle vendite di ottobre 2026 (stesse proprietà di
 * SampleDataGeneratorIT, così il contesto e i dati generati si riusano). Due settimane di giacenze bastano
 * per le verifiche e tengono il test veloce.
 */
@SpringBootTest(properties = {
        "retail.generator.enabled=true",
        "retail.generator.start-date=2026-10-01",
        "retail.generator.end-date=2026-10-31",
        "retail.generator.scale=0.05"
})
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class DatiAssortimentoIT {

    static final LocalDate OGGI = LocalDate.of(2026, 11, 2); // lunedì

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JdbcClient client;

    @Autowired
    Clock clock;

    @Autowired
    AssortimentoService assortimento;

    DatiAssortimento dati;

    @BeforeEach
    void aggiorna() {
        dati = new DatiAssortimento(client, clock, true, 2);
        dati.aggiorna(OGGI);
    }

    @Test
    void ciSonoDueRilevazioniDelLunediSenzaGiacenzeNegative() {
        assertThat(jdbc.queryForList("SELECT DISTINCT snapshot_date FROM stock_snapshot ORDER BY 1", LocalDate.class))
                .containsExactly(LocalDate.of(2026, 10, 26), OGGI);
        assertThat(count("SELECT COUNT(*) FROM stock_snapshot WHERE on_hand < 0")).isZero();
        assertThat(count("SELECT SUM(on_hand) FROM stock_snapshot WHERE snapshot_date = '2026-11-02'")).isPositive();
    }

    @Test
    void iResiSonoFraLoZeroCinqueEIlTrePerCentoEDopoLaVendita() {
        long venduti = count("SELECT SUM(quantity) FROM sale");
        long resi = count("SELECT COUNT(*) FROM sales_return");
        assertThat(resi * 1000 / venduti).isBetween(5L, 30L);
        assertThat(count("SELECT COUNT(*) FROM sales_return WHERE return_date > '2026-11-02'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sales_return WHERE return_date <= sale_date")).isZero();
        // ogni reso corrisponde a una riga di vendita dello stesso negozio e della stessa variante
        assertThat(count("""
                SELECT COUNT(*) FROM sales_return r
                LEFT JOIN sale s ON s.id = r.sale_id AND s.store_id = r.store_id AND s.variant_id = r.variant_id
                WHERE s.id IS NULL""")).isZero();
    }

    @Test
    void unSecondoAggiornamentoNonCambiaNulla() {
        String prima = impronta();
        DatiAssortimento.Esito esito = dati.aggiorna(OGGI);

        assertThat(esito.settimaneAggiunte()).isZero();
        assertThat(impronta()).isEqualTo(prima);
    }

    @Test
    void ilServizioRestituisceGiacenzeEResiCoerenti() {
        ReportGiacenze giacenze = assortimento.giacenze(OGGI, null, null);
        assertThat(giacenze.rilevazione()).isEqualTo(OGGI);
        assertThat(giacenze.righe()).isNotEmpty();
        assertThat(giacenze.righe().stream().mapToLong(r -> r.giacenza()).sum())
                .isEqualTo(count("SELECT SUM(on_hand) FROM stock_snapshot WHERE snapshot_date = '2026-11-02'"));

        ReportGiacenze running = assortimento.giacenze(OGGI, "MI01", "Running");
        assertThat(running.raggruppamento()).isEqualTo("taglia");

        ReportResi resi = assortimento.resi(new DateRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)), null);
        assertThat(resi.totale().pezziVenduti()).isEqualTo(count("SELECT SUM(quantity) FROM sale"));
        assertThat(resi.perMotivo()).isNotEmpty();
    }

    private String impronta() {
        return jdbc.queryForObject("""
                SELECT CONCAT((SELECT COUNT(*) FROM stock_snapshot), '|', (SELECT SUM(on_hand) FROM stock_snapshot), '|',
                              (SELECT COUNT(*) FROM sales_return), '|', (SELECT SUM(amount) FROM sales_return))""",
                String.class);
    }

    private long count(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0 : value;
    }
}
