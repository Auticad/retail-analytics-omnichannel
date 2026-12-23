package io.github.auticad.retail.service;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.auticad.retail.dto.AnalisiOutlet;
import io.github.auticad.retail.dto.BilancioStagione;
import io.github.auticad.retail.dto.PropostaAssortimento;
import io.github.auticad.retail.dto.ReportProposte;
import io.github.auticad.retail.generator.GiacenzeAggiornate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fase 16: salva ogni giorno le proposte di assortimento e il margine di stagione calcolati dal motore, perché
 * Power BI legge tabelle e non può chiedere il calcolo. Il motore resta l'unico che decide: qui le cifre si copiano.
 *
 * <p>Una fotografia per giorno di valutazione: ripetere lo stesso giorno la sostituisce. Si conservano le ultime
 * {@code retail.assortimento.fotografia.giorni} giornate, per non far crescere senza fine il modello importato.
 */
@Component
public class FotografiaAssortimento {

    private static final Logger log = LoggerFactory.getLogger(FotografiaAssortimento.class);

    private static final String INSERISCI_PROPOSTA = """
            INSERT INTO assortment_proposal (snapshot_date, action, store_id, sku, product_id, variant_id, stock_date,
                priority, season, phase, on_hand, sold_8_weeks, coverage_weeks, order_quantity, discount_percent,
                list_price, discounted_price, margin_after_discount_pct, tied_capital, apply_from, sales_week, reason)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String INSERISCI_BILANCIO = """
            INSERT INTO season_balance (snapshot_date, store_id, season, season_year, phase, revenue_to_date,
                cost_to_date, margin_to_date_pct, on_hand, stock_cost, expected_revenue, season_margin_pct,
                margin_headroom, below_threshold, reduced_discounts, clearance_loss, outlet_basis, outlet_pieces,
                outlet_cost, outlet_revenue, outlet_profit, margin_with_outlet_pct)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    /** Esito di una fotografia, per il log e per i test. */
    public record Esito(LocalDate giorno, int proposte, int bilanci) {
    }

    private record Variante(long id, long articolo) {
    }

    private final ProposteAssortimentoService motore;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transazione;
    private final int giorniConservati;

    public FotografiaAssortimento(ProposteAssortimentoService motore, JdbcTemplate jdbc,
                                  PlatformTransactionManager transazioni,
                                  @Value("${retail.assortimento.fotografia.giorni:90}") int giorniConservati) {
        this.motore = motore;
        this.jdbc = jdbc;
        this.transazione = new TransactionTemplate(transazioni);
        this.giorniConservati = Math.max(1, giorniConservati);
    }

    /** Dopo giacenze e resi. Un errore qui non deve fermare nient'altro: resta la fotografia del giorno prima. */
    @EventListener
    public void suGiacenzeAggiornate(GiacenzeAggiornate evento) {
        try {
            fotografa(evento.giorno());
        } catch (RuntimeException e) {
            log.error("Fotografia dell'assortimento non salvata: {}", e.getMessage(), e);
        }
    }

    /** Calcola le proposte alla data e le salva al posto di quelle già presenti per lo stesso giorno. */
    public synchronized Esito fotografa(LocalDate giorno) {
        ReportProposte report;
        try {
            report = motore.completo(giorno);
        } catch (IllegalArgumentException e) {
            log.warn("Fotografia dell'assortimento non salvata: {}", e.getMessage());
            return new Esito(giorno, 0, 0);
        }
        List<Object[]> proposte = righeProposte(giorno, report);
        List<Object[]> bilanci = righeBilanci(giorno, report);
        LocalDate primoConservato = giorno.minusDays(giorniConservati);
        transazione.executeWithoutResult(stato -> {
            for (String tabella : List.of("assortment_proposal", "season_balance")) {
                jdbc.update("DELETE FROM " + tabella + " WHERE snapshot_date = ? OR snapshot_date < ?",
                        giorno, primoConservato);
            }
            jdbc.batchUpdate(INSERISCI_PROPOSTA, proposte);
            jdbc.batchUpdate(INSERISCI_BILANCIO, bilanci);
        });
        log.info("Fotografia dell'assortimento del {}: {} proposte e {} bilanci di stagione",
                giorno, proposte.size(), bilanci.size());
        return new Esito(giorno, proposte.size(), bilanci.size());
    }

    private List<Object[]> righeProposte(LocalDate giorno, ReportProposte report) {
        Map<String, Long> negozi = codici("SELECT code, id FROM store");
        Map<String, Long> articoli = codici("SELECT sku, id FROM product");
        Map<String, Variante> varianti = new HashMap<>();
        jdbc.query("SELECT sku, id, product_id FROM product_variant", rs -> {
            varianti.put(rs.getString("sku"), new Variante(rs.getLong("id"), rs.getLong("product_id")));
        });
        List<PropostaAssortimento> tutte = new ArrayList<>(report.riassortimenti());
        tutte.addAll(report.sconti());
        List<Object[]> righe = new ArrayList<>(tutte.size());
        for (PropostaAssortimento p : tutte) {
            // il riordino è per variante (taglia e colore), lo sconto per articolo
            Variante variante = p.quantitaDaOrdinare() == null ? null : varianti.get(p.sku());
            Long articolo = variante != null ? Long.valueOf(variante.articolo()) : articoli.get(p.sku());
            righe.add(new Object[] {giorno, p.azione().name(), negozi.get(p.negozio()), p.sku(), articolo,
                    variante == null ? null : variante.id(), report.rilevazione(), p.priorita().name(), p.stagione(),
                    p.fase(), p.giacenza(), p.vendutoUltime8Settimane(), p.coperturaSettimane(),
                    p.quantitaDaOrdinare(), p.scontoPercento(), p.prezzoListino(), p.prezzoScontato(),
                    p.margineDopoScontoPercento(), p.capitaleImmobilizzato(),
                    p.applicaDal() == null ? null : Date.valueOf(p.applicaDal()), p.settimanaSaldi(), p.motivo()});
        }
        return righe;
    }

    private List<Object[]> righeBilanci(LocalDate giorno, ReportProposte report) {
        Map<String, Long> negozi = codici("SELECT code, id FROM store");
        Map<String, AnalisiOutlet> outlet = new HashMap<>();
        for (AnalisiOutlet a : report.outlet()) {
            outlet.put(a.negozio() + "|" + a.stagione(), a);
        }
        List<Object[]> righe = new ArrayList<>(report.bilanci().size());
        for (BilancioStagione b : report.bilanci()) {
            AnalisiOutlet a = outlet.get(b.negozio() + "|" + b.stagione());
            righe.add(new Object[] {giorno, negozi.get(b.negozio()), b.stagione(), b.annata(), b.fase(),
                    b.fatturatoRealizzato(), b.costoRealizzato(), b.margineRealizzato(), b.pezziInGiacenza(),
                    b.capitaleResiduo(), b.ricavoAttesoResiduo(), b.margineStagione(), b.margineDiManovra(),
                    b.sottoSoglia(), b.scontiRidotti(), b.perditaLiquidazioni(),
                    a == null ? null : a.base(), a == null ? null : a.pezziResiduo(),
                    a == null ? null : a.capitaleAlCosto(), a == null ? null : a.ricavoAtteso(),
                    a == null ? null : a.utilePerditaVsCosto(), a == null ? null : a.margineConOutlet()});
        }
        return righe;
    }

    private Map<String, Long> codici(String query) {
        Map<String, Long> mappa = new HashMap<>();
        jdbc.query(query, rs -> {
            mappa.put(rs.getString(1), rs.getLong(2));
        });
        return mappa;
    }
}
