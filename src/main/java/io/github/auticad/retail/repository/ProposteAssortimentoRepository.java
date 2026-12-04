package io.github.auticad.retail.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Fase 12-bis, riletta nella 12-ter: legge dalla vista v_giacenza_variante e dalle vendite le righe candidate del motore di
 * assortimento. Le soglie sono portate nella query (parametri), così arrivano all'applicazione solo le
 * varianti che possono diventare un riordino e gli articoli che possono diventare uno sconto; la decisione
 * finale, con le stagioni e i margini, è di {@code RegoleAssortimento}. Le vendite seguono la definizione
 * delle giacenze della fase 11-bis: le 8 settimane che precedono il lunedì della rilevazione.
 * I filtri facoltativi hanno la forma {@code (:x IS NULL OR colonna = :x)}.
 *
 * <p>Fase 12-ter: ogni query legge anche i pezzi venduti nelle ultime 2 settimane (dentro le 8), che servono a
 * riconoscere gli articoli fermi. Fase 12-quater: {@link #articoliStagionali} dà tutto il residuo stagionale (il
 * servizio ne ricava gli articoli lenti e lo stock della stagione per negozio) e {@link #venditeStagione} il
 * fatturato e il costo già realizzati, per il margine medio di stagione.
 */
@Repository
public class ProposteAssortimentoRepository {

    /** Una variante in un negozio con giacenza bassa rispetto alle vendite. */
    public record VarianteRow(String negozio, String skuVariante, String skuArticolo, String articolo, String categoria,
                              String stagione, String taglia, String colore, long giacenza, long venduto8) {
    }

    /** Un articolo in un negozio, somma delle sue varianti, con prezzo di listino e costo. */
    public record ArticoloRow(String negozio, String skuArticolo, String articolo, String categoria, String stagione,
                              long giacenza, long venduto8, long venduto2, BigDecimal listino, BigDecimal costo) {
    }

    /** Fatturato e costo realizzati da una stagione in un negozio. */
    public record VenditeStagioneRow(String negozio, BigDecimal fatturato, BigDecimal costo) {
    }

    /** Totali storici di una stagione. */
    public record StagioneRow(String stagione, long articoli, long giacenza, long venduto8) {
    }

    private static final String VENDITE_8_SETTIMANE = """
            LEFT JOIN (SELECT s.store_id, s.variant_id, SUM(s.quantity) AS pezzi,
                              SUM(CASE WHEN s.sale_date >= :inizio2 THEN s.quantity ELSE 0 END) AS pezzi2
                       FROM sale s
                       WHERE s.sale_date >= :inizio AND s.sale_date < :rilevazione AND s.variant_id IS NOT NULL
                       GROUP BY s.store_id, s.variant_id) w
                   ON w.store_id = g.store_id AND w.variant_id = g.variant_id
            """;

    private static final String FILTRI = """
              AND (:negozio IS NULL OR g.store_id = :negozio)
              AND (:categoria IS NULL OR g.category_id = :categoria)
            """;

    private final JdbcClient jdbc;

    public ProposteAssortimentoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Varianti che hanno venduto nelle 8 settimane e la cui giacenza copre meno delle settimane di consegna:
     * giacenza / (venduto8 / 8) &lt; consegna, cioè giacenza * 8 &lt; venduto8 * consegna.
     */
    public List<VarianteRow> variantiDaRiordinare(LocalDate rilevazione, Long negozio, Long categoria,
                                                  int leadTimeSettimane) {
        String sql = """
                SELECT g.store_code AS negozio, g.variant_sku AS sku_variante, g.article_sku, g.article, g.category, g.season,
                       g.size_label AS taglia, g.color AS colore, g.on_hand AS giacenza,
                       COALESCE(w.pezzi, 0) AS venduto8
                FROM v_giacenza_variante g
                """ + VENDITE_8_SETTIMANE + """
                WHERE g.snapshot_date = :rilevazione
                  AND COALESCE(w.pezzi, 0) > 0
                  AND g.on_hand * 8 < COALESCE(w.pezzi, 0) * :lead
                """ + FILTRI + """
                ORDER BY g.store_code, g.variant_sku
                """;
        return jdbc.sql(sql)
                .param("rilevazione", rilevazione).param("inizio", rilevazione.minusWeeks(8))
                .param("inizio2", rilevazione.minusWeeks(2))
                .param("negozio", negozio).param("categoria", categoria).param("lead", leadTimeSettimane)
                .query((rs, n) -> new VarianteRow(rs.getString("negozio"), rs.getString("sku_variante"),
                        rs.getString("article_sku"), rs.getString("article"), rs.getString("category"),
                        rs.getString("season"), rs.getString("taglia"), rs.getString("colore"),
                        rs.getLong("giacenza"), rs.getLong("venduto8")))
                .list();
    }

    /**
     * Tutti gli articoli stagionali (PE e AI) in giacenza in un negozio, con le vendite delle 8 settimane e delle
     * ultime 2: sono il residuo della stagione. Quali sono lenti lo decide {@code RegoleAssortimento}; la somma delle
     * giacenze per negozio e stagione è lo stock su cui si misura la quota dei più fermi. Nessun filtro di categoria
     * (il filtro, se c'è, si applica all'elenco, non al bilancio di stagione).
     */
    public List<ArticoloRow> articoliStagionali(LocalDate rilevazione, Long negozio) {
        String sql = """
                SELECT g.store_code AS negozio, g.article_sku, g.article, g.category, g.season,
                       g.list_price, g.unit_cost,
                       SUM(g.on_hand) AS giacenza, SUM(COALESCE(w.pezzi, 0)) AS venduto8,
                       SUM(COALESCE(w.pezzi2, 0)) AS venduto2
                FROM v_giacenza_variante g
                """ + VENDITE_8_SETTIMANE + """
                WHERE g.snapshot_date = :rilevazione AND g.season IN ('PE', 'AI')
                  AND (:negozio IS NULL OR g.store_id = :negozio)
                GROUP BY g.store_id, g.store_code, g.product_id, g.article_sku, g.article, g.category, g.season,
                         g.list_price, g.unit_cost
                HAVING SUM(g.on_hand) >= 1
                ORDER BY g.store_code, g.article_sku
                """;
        return jdbc.sql(sql)
                .param("rilevazione", rilevazione).param("inizio", rilevazione.minusWeeks(8))
                .param("inizio2", rilevazione.minusWeeks(2)).param("negozio", negozio)
                .query((rs, n) -> new ArticoloRow(rs.getString("negozio"), rs.getString("article_sku"),
                        rs.getString("article"), rs.getString("category"), rs.getString("season"),
                        rs.getLong("giacenza"), rs.getLong("venduto8"), rs.getLong("venduto2"),
                        rs.getBigDecimal("list_price"), rs.getBigDecimal("unit_cost")))
                .list();
    }

    /**
     * Fatturato e costo delle vendite di una stagione (PE o AI) in un negozio dall'inizio della stagione fino al giorno
     * prima della rilevazione: lo stesso confine delle giacenze, così un pezzo venduto non compare anche nel residuo.
     * Gli importi sono quelli delle righe di vendita (amount e cost_amount).
     */
    public List<VenditeStagioneRow> venditeStagione(String stagione, LocalDate dal, LocalDate rilevazione,
                                                    Long negozio) {
        String sql = """
                SELECT st.code AS negozio, SUM(s.amount) AS fatturato, SUM(s.cost_amount) AS costo
                FROM sale s
                JOIN product p ON p.id = s.product_id
                JOIN store st ON st.id = s.store_id
                WHERE p.season = :stagione AND s.sale_date >= :dal AND s.sale_date < :rilevazione
                  AND (:negozio IS NULL OR s.store_id = :negozio)
                GROUP BY s.store_id, st.code
                ORDER BY st.code
                """;
        return jdbc.sql(sql)
                .param("stagione", stagione).param("dal", dal).param("rilevazione", rilevazione)
                .param("negozio", negozio)
                .query((rs, n) -> new VenditeStagioneRow(rs.getString("negozio"), rs.getBigDecimal("fatturato"),
                        rs.getBigDecimal("costo")))
                .list();
    }

    /** Totali storici per stagione stagionale (PE e AI): articoli, giacenza e venduto delle 8 settimane. */
    public List<StagioneRow> stagioni(LocalDate rilevazione, Long negozio, Long categoria) {
        String sql = """
                SELECT g.season, COUNT(DISTINCT g.product_id) AS articoli, SUM(g.on_hand) AS giacenza,
                       SUM(COALESCE(w.pezzi, 0)) AS venduto8
                FROM v_giacenza_variante g
                """ + VENDITE_8_SETTIMANE + """
                WHERE g.snapshot_date = :rilevazione AND g.season IN ('PE', 'AI')
                """ + FILTRI + """
                GROUP BY g.season
                ORDER BY g.season
                """;
        return jdbc.sql(sql)
                .param("rilevazione", rilevazione).param("inizio", rilevazione.minusWeeks(8))
                .param("inizio2", rilevazione.minusWeeks(2))
                .param("negozio", negozio).param("categoria", categoria)
                .query((rs, n) -> new StagioneRow(rs.getString("season"), rs.getLong("articoli"),
                        rs.getLong("giacenza"), rs.getLong("venduto8")))
                .list();
    }
}
