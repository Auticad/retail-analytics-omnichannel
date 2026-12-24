package io.github.auticad.retail.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

import io.github.auticad.retail.TestcontainersConfiguration;
import io.github.auticad.retail.service.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * I numeri del blocco serale su MySQL reale: le tabelle sono svuotate e riempite riga per riga, in una transazione
 * annullata alla fine. Stesse proprietà di RetailAnalyticsApplicationIT, così il contesto (e il database) si riusa.
 */
@SpringBootTest(properties = {
        "springdoc.writer-with-default-pretty-printer=true",
        "springdoc.writer-with-order-by-keys=true",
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
class EveningBlockIT {

    @Autowired
    EveningBlockService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Clock clock;

    LocalDate oggi;
    LocalDate ieri;
    long mi01;
    long bg01;
    long web;
    long variante;
    long prodotto;

    @BeforeEach
    void datiDiProva() {
        oggi = LocalDate.now(clock);
        ieri = oggi.minusDays(1);
        for (String tabella : new String[] {"forecast", "forecast_run", "stock_snapshot", "sales_return",
                "assortment_proposal", "season_balance"}) {
            jdbc.update("DELETE FROM " + tabella);
        }
        mi01 = negozio("MI01");
        bg01 = negozio("BG01");
        web = negozio("WEB01");
        variante = jdbc.queryForObject("SELECT MIN(id) FROM product_variant", Long.class);
        prodotto = jdbc.queryForObject("SELECT product_id FROM product_variant WHERE id = ?", Long.class, variante);
        jdbc.update("UPDATE product SET unit_cost = 10 WHERE id = ?", prodotto);
    }

    @Test
    void sommaLePrevisioniDeiNegoziNeiSetteGiorniSuccessivi() {
        long calcolo = calcolo("OPERATIVA", ieri);
        previsione(calcolo, mi01, oggi, "vendite", "100.00", null);
        previsione(calcolo, bg01, oggi, "vendite", "50.00", null);
        previsione(calcolo, mi01, oggi.plusDays(6), "vendite", "200.00", null);
        previsione(calcolo, mi01, oggi.plusDays(7), "vendite", "9000.00", null);   // ottavo giorno: fuori
        previsione(calcolo, mi01, oggi, "ingressi", "40.00", null);
        previsione(calcolo, web, oggi, "vendite", "70.00", null);
        // una ricostruzione successiva non cambia la data del calcolo operativo
        calcolo("RICOSTRUITA", ieri.minusDays(10));
        // consuntivi di ieri: soglie 25% per le vendite e 20% per gli ingressi, confronto stretto
        previsione(calcolo, mi01, ieri, "vendite", "100.00", "25.0");
        previsione(calcolo, bg01, ieri, "vendite", "100.00", "-25.1");
        previsione(calcolo, mi01, ieri, "ingressi", "100.00", "20.1");
        previsione(calcolo, bg01, ieri, "ingressi", "100.00", "5.0");
        previsione(calcolo, web, ieri, "vendite", "100.00", "90.0");              // l'online non entra

        EveningBlock.Previsioni p = service.dati(null).previsioni();

        assertThat(p.calcolo()).isEqualTo(ieri);
        assertThat(p.dal()).isEqualTo(oggi);
        assertThat(p.al()).isEqualTo(oggi.plusDays(6));
        assertThat(p.vendite()).isEqualByComparingTo("350");
        assertThat(p.ingressi()).isEqualTo(40);
        assertThat(p.online()).isEqualByComparingTo("70");
        assertThat(p.giorni()).extracting(EveningBlock.VenditeGiorno::data).containsExactly(oggi, oggi.plusDays(6));
        assertThat(p.confronti()).isEqualTo(4);
        assertThat(p.oltreVendite()).isEqualTo(1);
        assertThat(p.oltreIngressi()).isEqualTo(1);
    }

    @Test
    void prendeLUltimaGiacenzaEIResiDegliUltimiVentottoGiorni() {
        giacenza(oggi.minusDays(14), mi01, 999);
        giacenza(oggi.minusDays(7), mi01, 3);
        giacenza(oggi.minusDays(7), bg01, 4);
        reso(1, ieri, 1, "30.00");
        reso(2, ieri.minusDays(27), 2, "20.00");
        reso(3, ieri.minusDays(28), 5, "500.00");   // troppo vecchio
        reso(4, oggi, 7, "700.00");                  // dopo il giorno chiesto

        EveningBlock dati = service.dati(null);

        assertThat(dati.giacenza().data()).isEqualTo(oggi.minusDays(7));
        assertThat(dati.giacenza().pezzi()).isEqualTo(7);
        assertThat(dati.giacenza().alCosto()).isEqualByComparingTo("70");
        assertThat(dati.resi().dal()).isEqualTo(ieri.minusDays(27));
        assertThat(dati.resi().al()).isEqualTo(ieri);
        assertThat(dati.resi().pezzi()).isEqualTo(3);
        assertThat(dati.resi().valore()).isEqualByComparingTo("50");
    }

    @Test
    void contaLeProposteDellUltimaFotografia() {
        proposta(oggi.minusDays(1), "RIASSORTIMENTO", mi01, "VECCHIA", "ALTA", null);
        proposta(oggi, "RIASSORTIMENTO", mi01, "A", "ALTA", null);
        proposta(oggi, "RIASSORTIMENTO", mi01, "B", "MEDIA", null);
        proposta(oggi, "SCONTO", mi01, "C", "MEDIA", "100.00");
        proposta(oggi, "SCONTO", bg01, "D", "ALTA", "25.50");
        margine(oggi, mi01, "PE", true);
        margine(oggi, mi01, "AI", true);
        margine(oggi, bg01, "PE", false);
        margine(oggi, bg01, "AI", false);

        EveningBlock.Assortimento a = service.dati(null).assortimento();

        assertThat(a.data()).isEqualTo(oggi);
        assertThat(a.riordini()).isEqualTo(2);
        assertThat(a.riordiniAlta()).isEqualTo(1);
        assertThat(a.sconti()).isEqualTo(2);
        assertThat(a.capitaleInSconto()).isEqualByComparingTo("125.50");
        assertThat(a.negoziSotto()).isEqualTo(1);
        assertThat(a.negoziTotali()).isEqualTo(2);
    }

    @Test
    void senzaDatiISingoliPannelliRestanoVuoti() {
        EveningBlock dati = service.dati(null);

        assertThat(dati.previsioni()).isNull();
        assertThat(dati.giacenza()).isNull();
        assertThat(dati.assortimento()).isNull();
        assertThat(dati.resi().pezzi()).isZero();
        assertThat(service.testo(null).text()).contains("Nessuna previsione calcolata.");
        assertThat(service.immagine(null).png()).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
    }

    @Test
    void ilGiornoSegueLeRegoleDellaSintesi() {
        assertThat(service.dati(null).giorno()).isEqualTo(ieri);
        assertThatThrownBy(() -> service.dati(oggi)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.dati(oggi.minusDays(31))).isInstanceOf(BadRequestException.class);
    }

    private long negozio(String codice) {
        return jdbc.queryForObject("SELECT id FROM store WHERE code = ?", Long.class, codice);
    }

    private long calcolo(String tipo, LocalDate origine) {
        jdbc.update("INSERT INTO forecast_run (run_type, origin_date, started_at, forecast_rows, model_rows, "
                + "skipped_rows, weather_status, serving_status) VALUES (?, ?, NOW(), 0, 0, 0, 'DISATTIVATO', "
                + "'NON_USATO')", tipo, origine);
        return jdbc.queryForObject("SELECT MAX(id) FROM forecast_run", Long.class);
    }

    private void previsione(long calcolo, long negozio, LocalDate giorno, String misura, String valore,
                            String scostamentoPct) {
        jdbc.update("INSERT INTO forecast (store_id, forecast_date, measure, forecast_value, forecast_source, "
                        + "reference_value, horizon_days, origin_date, deviation_pct, run_id) "
                        + "VALUES (?, ?, ?, ?, 'riferimento', 0, 1, ?, ?, ?)",
                negozio, giorno, misura, new BigDecimal(valore), ieri,
                scostamentoPct == null ? null : new BigDecimal(scostamentoPct), calcolo);
    }

    private void giacenza(LocalDate giorno, long negozio, int pezzi) {
        jdbc.update("INSERT INTO stock_snapshot (snapshot_date, store_id, variant_id, on_hand) VALUES (?, ?, ?, ?)",
                giorno, negozio, variante, pezzi);
    }

    private void reso(long vendita, LocalDate giorno, int pezzi, String importo) {
        jdbc.update("INSERT INTO sales_return (sale_id, sale_date, return_date, store_id, channel, variant_id, "
                        + "quantity, amount, reason) VALUES (?, ?, ?, ?, 'STORE', ?, ?, ?, 'TAGLIA')",
                vendita, giorno.minusDays(3), giorno, mi01, variante, pezzi, new BigDecimal(importo));
    }

    private void proposta(LocalDate giorno, String azione, long negozio, String sku, String priorita,
                          String capitale) {
        jdbc.update("INSERT INTO assortment_proposal (snapshot_date, action, store_id, sku, product_id, stock_date, "
                        + "priority, on_hand, sold_8_weeks, tied_capital, reason) VALUES (?, ?, ?, ?, ?, ?, ?, 1, 0, "
                        + "?, 'prova')",
                giorno, azione, negozio, sku, prodotto, giorno, priorita,
                capitale == null ? null : new BigDecimal(capitale));
    }

    private void margine(LocalDate giorno, long negozio, String stagione, boolean sotto) {
        jdbc.update("INSERT INTO season_balance (snapshot_date, store_id, season, season_year, phase, "
                        + "revenue_to_date, cost_to_date, on_hand, stock_cost, expected_revenue, below_threshold, "
                        + "reduced_discounts, clearance_loss) VALUES (?, ?, ?, ?, 'PIENA', 0, 0, 0, 0, 0, ?, 0, 0)",
                giorno, negozio, stagione, stagione + "26", sotto);
    }
}
