package io.github.auticad.retail.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Fase 11-bis: vendite per taglia, giacenze del lunedì (stock_snapshot) e resi (sales_return).
 * I filtri facoltativi usano la forma {@code (:x IS NULL OR colonna = :x)}: un parametro nullo vale "tutti".
 * Le vendite seguono le regole dei KPI: tabella sale, data = sale_date, canale = quello del negozio (WEB01 online).
 */
@Repository
public class AssortimentoRepository {

    /** Pezzi e fatturato di una taglia di una categoria. */
    public record TagliaRow(String categoria, String taglia, long pezzi, BigDecimal fatturato) {
    }

    /** Totali di giacenza di un gruppo (categoria o taglia). */
    public record GiacenzaRow(String gruppo, long giacenza, long venduto4, long rotture, long eccedenze) {
    }

    /** Una variante in un negozio, per gli elenchi di rotture ed eccedenze. */
    public record VarianteRow(String negozio, String sku, String articolo, String taglia, String colore, long giacenza,
                              long venduto8) {
    }

    /** Pezzi venduti di un gruppo nel periodo. */
    public record VendutoRow(String gruppo, long pezzi) {
    }

    /** Pezzi e importo resi di un gruppo nel periodo. */
    public record ResoRow(String gruppo, long pezzi, BigDecimal importo) {
    }

    /** Articolo con pezzi venduti e resi nel periodo. */
    public record ArticoloResiRow(String sku, String articolo, String categoria, long venduti, long resi) {
    }

    /** Ordine delle taglie del catalogo: abbigliamento, calzature, impugnature, taglia unica. */
    static final String ORDINE_TAGLIE =
            "FIELD(v.size_label, 'S', 'M', 'L', 'XL', 'XXL', '39', '40', '41', '42', '43', '44', '45', 'G2', 'G3', 'UNICA')";

    /** Un'eccedenza ha almeno 3 pezzi e più di 16 settimane di copertura: giacenza > 2 × vendite di 8 settimane. */
    static final String CONDIZIONE_ECCEDENZA = "k.on_hand >= 3 AND k.on_hand > 2 * COALESCE(w8.pezzi, 0)";
    /** Una rottura è una variante a zero che nelle 8 settimane precedenti ha venduto. */
    static final String CONDIZIONE_ROTTURA = "k.on_hand = 0 AND COALESCE(w8.pezzi, 0) > 0";

    private static final String VENDITE_VARIANTE = """
            LEFT JOIN (SELECT s.store_id, s.variant_id, SUM(s.quantity) AS pezzi
                       FROM sale s
                       WHERE s.sale_date >= :inizio%1$s AND s.sale_date < :rilevazione AND s.variant_id IS NOT NULL
                         AND (:negozio IS NULL OR s.store_id = :negozio)
                       GROUP BY s.store_id, s.variant_id) w%1$s
                   ON w%1$s.store_id = k.store_id AND w%1$s.variant_id = k.variant_id
            """;

    private static final String DA_GIACENZE = """
            FROM stock_snapshot k
            JOIN store st ON st.id = k.store_id
            JOIN product_variant v ON v.id = k.variant_id
            JOIN product p ON p.id = v.product_id
            JOIN category c ON c.id = p.category_id
            """ + VENDITE_VARIANTE.formatted("4") + VENDITE_VARIANTE.formatted("8") + """
            WHERE k.snapshot_date = :rilevazione
              AND (:negozio IS NULL OR k.store_id = :negozio)
              AND (:categoria IS NULL OR c.id = :categoria)
            """;

    private final JdbcClient jdbc;

    public AssortimentoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ anagrafiche

    public Optional<Long> negozio(String codice) {
        return jdbc.sql("SELECT id FROM store WHERE code = :codice").param("codice", codice)
                .query(Long.class).optional();
    }

    public List<String> codiciNegozi() {
        return jdbc.sql("SELECT code FROM store WHERE active = 1 ORDER BY code").query(String.class).list();
    }

    public Optional<Long> categoria(String nome) {
        return jdbc.sql("SELECT id FROM category WHERE LOWER(name) = LOWER(:nome)").param("nome", nome)
                .query(Long.class).optional();
    }

    public List<String> nomiCategorie() {
        return jdbc.sql("SELECT name FROM category ORDER BY name").query(String.class).list();
    }

    // ------------------------------------------------------------------ vendite per taglia

    public List<TagliaRow> venditePerTaglia(LocalDate dal, LocalDate al, Long negozio, Long categoria) {
        String sql = """
                SELECT c.name AS categoria, v.size_label AS taglia,
                       SUM(s.quantity) AS pezzi, SUM(s.amount) AS fatturato
                FROM sale s
                JOIN product_variant v ON v.id = s.variant_id
                JOIN product p ON p.id = s.product_id
                JOIN category c ON c.id = p.category_id
                WHERE s.sale_date BETWEEN :dal AND :al
                  AND (:negozio IS NULL OR s.store_id = :negozio)
                  AND (:categoria IS NULL OR c.id = :categoria)
                GROUP BY c.name, v.size_label
                ORDER BY c.name, MIN(%s)
                """.formatted(ORDINE_TAGLIE);
        return jdbc.sql(sql).param("dal", dal).param("al", al).param("negozio", negozio).param("categoria", categoria)
                .query((rs, n) -> new TagliaRow(rs.getString("categoria"), rs.getString("taglia"),
                        rs.getLong("pezzi"), rs.getBigDecimal("fatturato")))
                .list();
    }

    // ------------------------------------------------------------------ giacenze

    /** Ultimo lunedì rilevato non successivo alla data indicata. */
    public Optional<LocalDate> rilevazione(LocalDate al) {
        return jdbc.sql("SELECT MAX(snapshot_date) FROM stock_snapshot WHERE snapshot_date <= :al")
                .param("al", al)
                .query((rs, n) -> rs.getObject(1, LocalDate.class)).list().stream()
                .filter(Objects::nonNull).findFirst();
    }

    /** Totali per categoria (perTaglia = false) o per taglia della categoria indicata (perTaglia = true). */
    public List<GiacenzaRow> giacenze(LocalDate rilevazione, Long negozio, Long categoria, boolean perTaglia) {
        String gruppo = perTaglia ? "v.size_label" : "c.name";
        String sql = "SELECT " + gruppo + " AS gruppo, SUM(k.on_hand) AS giacenza, "
                + "SUM(COALESCE(w4.pezzi, 0)) AS venduto4, "
                + "SUM(CASE WHEN " + CONDIZIONE_ROTTURA + " THEN 1 ELSE 0 END) AS rotture, "
                + "SUM(CASE WHEN " + CONDIZIONE_ECCEDENZA + " THEN 1 ELSE 0 END) AS eccedenze "
                + DA_GIACENZE
                + "GROUP BY " + gruppo + " ORDER BY " + (perTaglia ? "MIN(" + ORDINE_TAGLIE + ")" : "c.name");
        return parametriGiacenze(jdbc.sql(sql), rilevazione, negozio, categoria)
                .query((rs, n) -> new GiacenzaRow(rs.getString("gruppo"), rs.getLong("giacenza"),
                        rs.getLong("venduto4"), rs.getLong("rotture"), rs.getLong("eccedenze")))
                .list();
    }

    /** Varianti a zero che vendevano, dalla più venduta nelle 8 settimane. */
    public List<VarianteRow> rotture(LocalDate rilevazione, Long negozio, Long categoria, int limite) {
        return varianti(CONDIZIONE_ROTTURA, "COALESCE(w8.pezzi, 0) DESC, v.sku, st.code",
                rilevazione, negozio, categoria, limite);
    }

    /** Varianti con più pezzi in eccesso rispetto alle vendite delle 8 settimane. */
    public List<VarianteRow> eccedenze(LocalDate rilevazione, Long negozio, Long categoria, int limite) {
        return varianti(CONDIZIONE_ECCEDENZA, "k.on_hand - COALESCE(w8.pezzi, 0) DESC, v.sku, st.code",
                rilevazione, negozio, categoria, limite);
    }

    private List<VarianteRow> varianti(String condizione, String ordine, LocalDate rilevazione, Long negozio,
                                       Long categoria, int limite) {
        String sql = "SELECT st.code AS negozio, v.sku, p.name AS articolo, v.size_label AS taglia, v.color AS colore, "
                + "k.on_hand AS giacenza, COALESCE(w8.pezzi, 0) AS venduto8 "
                + DA_GIACENZE
                + "AND " + condizione + " ORDER BY " + ordine + " LIMIT :limite";
        return parametriGiacenze(jdbc.sql(sql), rilevazione, negozio, categoria)
                .param("limite", limite)
                .query((rs, n) -> new VarianteRow(rs.getString("negozio"), rs.getString("sku"),
                        rs.getString("articolo"), rs.getString("taglia"), rs.getString("colore"),
                        rs.getLong("giacenza"), rs.getLong("venduto8")))
                .list();
    }

    private static JdbcClient.StatementSpec parametriGiacenze(JdbcClient.StatementSpec spec, LocalDate rilevazione,
                                                             Long negozio, Long categoria) {
        return spec.param("rilevazione", rilevazione)
                .param("inizio4", rilevazione.minusWeeks(4))
                .param("inizio8", rilevazione.minusWeeks(8))
                .param("negozio", negozio)
                .param("categoria", categoria);
    }

    // ------------------------------------------------------------------ resi

    /** Pezzi venduti nel periodo raggruppati per canale, categoria o taglia ("channel", "category", "size"). */
    public List<VendutoRow> venduti(LocalDate dal, LocalDate al, String canale, String per) {
        String gruppo = gruppoResi(per, "st.channel");
        String sql = "SELECT " + gruppo + " AS gruppo, SUM(s.quantity) AS pezzi "
                + """
                FROM sale s
                JOIN store st ON st.id = s.store_id
                JOIN product_variant v ON v.id = s.variant_id
                JOIN product p ON p.id = s.product_id
                JOIN category c ON c.id = p.category_id
                WHERE s.sale_date BETWEEN :dal AND :al
                  AND (:canale IS NULL OR st.channel = :canale)
                """
                + "GROUP BY " + gruppo + " ORDER BY MIN(" + ordineResi(per, "st.channel") + ")";
        return jdbc.sql(sql).param("dal", dal).param("al", al).param("canale", canale)
                .query((rs, n) -> new VendutoRow(rs.getString("gruppo"), rs.getLong("pezzi")))
                .list();
    }

    /** Pezzi e importo resi nel periodo (data del reso) per canale, categoria, taglia o motivo ("reason"). */
    public List<ResoRow> resi(LocalDate dal, LocalDate al, String canale, String per) {
        String gruppo = gruppoResi(per, "r.channel");
        String sql = "SELECT " + gruppo + " AS gruppo, SUM(r.quantity) AS pezzi, SUM(r.amount) AS importo "
                + """
                FROM sales_return r
                JOIN product_variant v ON v.id = r.variant_id
                JOIN product p ON p.id = v.product_id
                JOIN category c ON c.id = p.category_id
                WHERE r.return_date BETWEEN :dal AND :al
                  AND (:canale IS NULL OR r.channel = :canale)
                """
                + "GROUP BY " + gruppo + " ORDER BY MIN(" + ordineResi(per, "r.channel") + ")";
        return jdbc.sql(sql).param("dal", dal).param("al", al).param("canale", canale)
                .query((rs, n) -> new ResoRow(rs.getString("gruppo"), rs.getLong("pezzi"), rs.getBigDecimal("importo")))
                .list();
    }

    /** Articoli con più resi in proporzione ai pezzi venduti, fra quelli con almeno {@code minimoVenduti} pezzi. */
    public List<ArticoloResiRow> articoliPiuResi(LocalDate dal, LocalDate al, String canale, int minimoVenduti,
                                                 int limite) {
        String sql = """
                SELECT p.sku, p.name AS articolo, c.name AS categoria, x.venduti, COALESCE(y.resi, 0) AS resi
                FROM (SELECT s.product_id, SUM(s.quantity) AS venduti
                      FROM sale s
                      JOIN store st ON st.id = s.store_id
                      WHERE s.sale_date BETWEEN :dal AND :al
                        AND (:canale IS NULL OR st.channel = :canale)
                      GROUP BY s.product_id
                      HAVING SUM(s.quantity) >= :minimo) x
                JOIN product p ON p.id = x.product_id
                JOIN category c ON c.id = p.category_id
                JOIN (SELECT v.product_id, SUM(r.quantity) AS resi
                      FROM sales_return r
                      JOIN product_variant v ON v.id = r.variant_id
                      WHERE r.return_date BETWEEN :dal AND :al
                        AND (:canale IS NULL OR r.channel = :canale)
                      GROUP BY v.product_id) y ON y.product_id = x.product_id
                ORDER BY y.resi / x.venduti DESC, x.venduti DESC, p.sku
                LIMIT :limite
                """;
        return jdbc.sql(sql).param("dal", dal).param("al", al).param("canale", canale)
                .param("minimo", minimoVenduti).param("limite", limite)
                .query((rs, n) -> new ArticoloResiRow(rs.getString("sku"), rs.getString("articolo"),
                        rs.getString("categoria"), rs.getLong("venduti"), rs.getLong("resi")))
                .list();
    }

    private static String gruppoResi(String per, String canale) {
        return switch (per) {
            case "channel" -> canale;
            case "category" -> "c.name";
            case "size" -> "v.size_label";
            case "reason" -> "r.reason";
            default -> throw new IllegalArgumentException("Raggruppamento non previsto: " + per);
        };
    }

    private static String ordineResi(String per, String canale) {
        return switch (per) {
            case "size" -> ORDINE_TAGLIE;
            case "category" -> "c.name";
            case "reason" -> "r.reason";
            default -> canale;
        };
    }
}
