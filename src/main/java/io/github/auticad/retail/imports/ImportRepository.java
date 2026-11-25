package io.github.auticad.retail.imports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.github.auticad.retail.dto.ImportRejectionResponse;
import io.github.auticad.retail.dto.ImportReport;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** Fase 8: accesso al database per l'import dei file dei negozi, con SQL esplicito come il resto del progetto. */
@Repository
public class ImportRepository {

    private final JdbcClient jdbc;
    private final JdbcTemplate template;

    public ImportRepository(JdbcClient jdbc, JdbcTemplate template) {
        this.jdbc = jdbc;
        this.template = template;
    }

    public record StoreRef(long id, String code, String channel, boolean active) {
        public boolean online() {
            return "ONLINE".equals(channel);
        }
    }

    public record VariantRef(long variantId, long productId, BigDecimal unitCost) {
    }

    public record ReceiptRef(long id, String source) {
    }

    public record NewLine(long transactionId, LocalDate saleDate, long storeId, long productId, long variantId,
                          int lineNo, int quantity, BigDecimal listPrice, BigDecimal unitPrice, BigDecimal amount,
                          BigDecimal costAmount, BigDecimal discountAmount, String priceReason) {
    }

    public record BatchRecord(String fileName, String fileHash, String fileType, Long storeId, LocalDate businessDate,
                              String status, int rowsRead, int rowsLoaded, int rowsDuplicate, int rowsUpdated,
                              int rowsRejected, int transactionsLoaded, long durationMs, String importedBy,
                              String message) {
    }

    // ---------------------------------------------------------------- anagrafiche

    public Optional<StoreRef> findStore(String code) {
        return jdbc.sql("SELECT id, code, channel, active FROM store WHERE code = :code")
                .param("code", code)
                .query((rs, n) -> new StoreRef(rs.getLong("id"), rs.getString("code"), rs.getString("channel"),
                        rs.getBoolean("active")))
                .optional();
    }

    /** Varianti con articolo e costo unitario, per gli EAN indicati. */
    public Map<String, VariantRef> findVariants(Collection<String> eans) {
        Map<String, VariantRef> result = new HashMap<>();
        if (eans.isEmpty()) {
            return result;
        }
        jdbc.sql("""
                SELECT v.ean, v.id, v.product_id, p.unit_cost
                FROM product_variant v
                JOIN product p ON p.id = v.product_id
                WHERE v.ean IN (:eans)""")
                .param("eans", eans)
                .query(rs -> {
                    result.put(rs.getString("ean"), new VariantRef(rs.getLong("id"), rs.getLong("product_id"),
                            rs.getBigDecimal("unit_cost")));
                });
        return result;
    }

    // ---------------------------------------------------------------- scontrini e righe

    /** Scontrini già presenti per negozio e giorno, per numero completo (MI01-20261124-00042). */
    public Map<String, ReceiptRef> existingReceipts(long storeId, LocalDate date) {
        Map<String, ReceiptRef> result = new HashMap<>();
        jdbc.sql("""
                SELECT id, transaction_number, source FROM sales_transaction
                WHERE store_id = :storeId AND business_date = :day""")
                .param("storeId", storeId)
                .param("day", date)
                .query(rs -> {
                    result.put(rs.getString("transaction_number"), new ReceiptRef(rs.getLong("id"), rs.getString("source")));
                });
        return result;
    }

    /** Righe già importate da CSV per negozio e giorno, come "idScontrino/riga". */
    public Set<String> existingCsvLines(long storeId, LocalDate date) {
        Set<String> result = new HashSet<>();
        jdbc.sql("""
                SELECT transaction_id, line_no FROM sale
                WHERE store_id = :storeId AND sale_date = :day AND line_no IS NOT NULL""")
                .param("storeId", storeId)
                .param("day", date)
                .query(rs -> {
                    result.add(rs.getLong("transaction_id") + "/" + rs.getInt("line_no"));
                });
        return result;
    }

    public long insertTransaction(long storeId, String channel, String number, LocalDate day, LocalDateTime createdAt,
                                  String register, String payment, int units, BigDecimal total) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO sales_transaction (store_id, channel, transaction_number, business_date, created_at,
                                               register_code, payment_method, status, source, units, total_amount)
                VALUES (:storeId, :channel, :number, :day, :createdAt, :register, :payment, 'COMPLETED', 'CSV',
                        :units, :total)""")
                .param("storeId", storeId)
                .param("channel", channel)
                .param("number", number)
                .param("day", day)
                .param("createdAt", createdAt)
                .param("register", register)
                .param("payment", payment)
                .param("units", units)
                .param("total", total)
                .update(keys);
        return keys.getKey().longValue();
    }

    /** Scontrino già importato a cui un file corretto aggiunge righe mancanti: si aggiornano i totali. */
    public void addToTransaction(long id, int units, BigDecimal amount) {
        jdbc.sql("UPDATE sales_transaction SET units = units + :units, total_amount = total_amount + :amount WHERE id = :id")
                .param("units", units)
                .param("amount", amount)
                .param("id", id)
                .update();
    }

    public void insertLines(List<NewLine> lines) {
        template.batchUpdate("""
                INSERT INTO sale (sale_date, store_id, product_id, quantity, unit_price, amount, cost_amount,
                                  transaction_id, variant_id, list_price, discount_amount, price_reason, line_no)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                lines, 500, (ps, l) -> {
                    ps.setObject(1, l.saleDate());
                    ps.setLong(2, l.storeId());
                    ps.setLong(3, l.productId());
                    ps.setInt(4, l.quantity());
                    ps.setBigDecimal(5, l.unitPrice());
                    ps.setBigDecimal(6, l.amount());
                    ps.setBigDecimal(7, l.costAmount());
                    ps.setLong(8, l.transactionId());
                    ps.setLong(9, l.variantId());
                    ps.setBigDecimal(10, l.listPrice());
                    ps.setBigDecimal(11, l.discountAmount());
                    ps.setString(12, l.priceReason());
                    ps.setInt(13, l.lineNo());
                });
    }

    // ---------------------------------------------------------------- ingressi e funnel

    public Map<Integer, Integer> traffic(long storeId, LocalDate date) {
        Map<Integer, Integer> result = new HashMap<>();
        jdbc.sql("SELECT hour_of_day, visitors FROM store_traffic WHERE store_id = :storeId AND business_date = :day")
                .param("storeId", storeId)
                .param("day", date)
                .query(rs -> {
                    result.put(rs.getInt("hour_of_day"), rs.getInt("visitors"));
                });
        return result;
    }

    /**
     * Al massimo 24 righe: un'istruzione per ora, senza batch. "AS n" (alias della riga nuova, MySQL 8.0.19+)
     * sostituisce la funzione VALUES(), deprecata; il batch riscritto dal driver non serve per così poche righe.
     */
    public void upsertTraffic(long storeId, LocalDate date, Map<Integer, Integer> visitorsByHour) {
        visitorsByHour.forEach((hour, visitors) -> jdbc.sql("""
                INSERT INTO store_traffic (store_id, business_date, hour_of_day, visitors)
                VALUES (:storeId, :day, :hour, :visitors) AS n
                ON DUPLICATE KEY UPDATE visitors = n.visitors""")
                .param("storeId", storeId)
                .param("day", date)
                .param("hour", hour)
                .param("visitors", visitors)
                .update());
    }

    /** Contatori del funnel online del giorno: sessioni, prodotti visti, carrelli, checkout, pagamenti, ordini. */
    public Optional<int[]> funnel(LocalDate date) {
        return jdbc.sql("""
                SELECT sessions, product_views, add_to_cart, checkouts, payments, orders
                FROM web_funnel_daily WHERE business_date = :day""")
                .param("day", date)
                .query((rs, n) -> new int[] {rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                        rs.getInt(6)})
                .optional();
    }

    public void upsertFunnel(LocalDate date, int[] v) {
        jdbc.sql("""
                INSERT INTO web_funnel_daily (business_date, sessions, product_views, add_to_cart, checkouts, payments, orders)
                VALUES (:day, :s, :pv, :ac, :co, :pa, :o) AS n
                ON DUPLICATE KEY UPDATE sessions = n.sessions, product_views = n.product_views,
                    add_to_cart = n.add_to_cart, checkouts = n.checkouts, payments = n.payments, orders = n.orders""")
                .param("day", date)
                .param("s", v[0]).param("pv", v[1]).param("ac", v[2]).param("co", v[3]).param("pa", v[4]).param("o", v[5])
                .update();
    }

    // ---------------------------------------------------------------- registro

    public record BatchRef(long id, String status) {
    }

    public Optional<BatchRef> findBatchByHash(String hash) {
        return jdbc.sql("SELECT id, status FROM import_batch WHERE file_hash = :hash")
                .param("hash", hash)
                .query((rs, n) -> new BatchRef(rs.getLong("id"), rs.getString("status")))
                .optional();
    }

    public long insertBatch(BatchRecord b, LocalDateTime importedAt) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO import_batch (file_name, file_hash, store_id, business_date, rows_loaded, rows_rejected,
                                          imported_at, file_type, status, rows_read, rows_duplicate, rows_updated,
                                          transactions_loaded, duration_ms, imported_by, message)
                VALUES (:fileName, :hash, :storeId, :day, :loaded, :rejected, :importedAt, :type, :status, :read,
                        :duplicate, :updated, :transactions, :duration, :by, :message)""")
                .param("fileName", truncate(b.fileName(), 200))
                .param("hash", b.fileHash())
                .param("storeId", b.storeId())
                .param("day", b.businessDate())
                .param("loaded", b.rowsLoaded())
                .param("rejected", b.rowsRejected())
                .param("importedAt", importedAt)
                .param("type", b.fileType())
                .param("status", b.status())
                .param("read", b.rowsRead())
                .param("duplicate", b.rowsDuplicate())
                .param("updated", b.rowsUpdated())
                .param("transactions", b.transactionsLoaded())
                .param("duration", (int) Math.min(Integer.MAX_VALUE, b.durationMs()))
                .param("by", truncate(b.importedBy(), 40))
                .param("message", truncate(b.message(), 300))
                .update(keys);
        return keys.getKey().longValue();
    }

    public void insertRejections(long batchId, List<SalesFileParser.Rejection> rejections) {
        template.batchUpdate("INSERT INTO import_rejection (batch_id, line_number, reason, content) VALUES (?, ?, ?, ?)",
                rejections, 500, (ps, r) -> {
                    ps.setLong(1, batchId);
                    ps.setInt(2, r.lineNumber());
                    ps.setString(3, truncate(r.reason(), 200));
                    ps.setString(4, truncate(r.content(), 500));
                });
    }

    /** Aggiorna durata ed esito finale, noti solo dopo aver scritto righe e scarti. */
    public void updateDuration(long batchId, long durationMs) {
        jdbc.sql("UPDATE import_batch SET duration_ms = :d WHERE id = :id")
                .param("d", (int) Math.min(Integer.MAX_VALUE, durationMs))
                .param("id", batchId)
                .update();
    }

    private static final String REPORT_SQL = """
            SELECT b.id, b.file_name, b.file_type, s.code, b.business_date, b.status, b.rows_read, b.rows_loaded,
                   b.rows_duplicate, b.rows_updated, b.rows_rejected, b.transactions_loaded, b.duration_ms,
                   b.imported_at, b.imported_by, b.message
            FROM import_batch b
            LEFT JOIN store s ON s.id = b.store_id
            """;

    public List<ImportReport> recentBatches(int limit) {
        return jdbc.sql(REPORT_SQL + " ORDER BY b.id DESC LIMIT :limit")
                .param("limit", limit)
                .query((rs, n) -> report(rs, List.of()))
                .list();
    }

    public Optional<ImportReport> batch(long id, int maxRejections) {
        List<ImportRejectionResponse> rejections = rejections(id, maxRejections);
        return jdbc.sql(REPORT_SQL + " WHERE b.id = :id")
                .param("id", id)
                .query((rs, n) -> report(rs, rejections))
                .optional();
    }

    public List<ImportRejectionResponse> rejections(long batchId, int limit) {
        return jdbc.sql("""
                SELECT line_number, reason, content FROM import_rejection
                WHERE batch_id = :id ORDER BY line_number, id LIMIT :limit""")
                .param("id", batchId)
                .param("limit", limit)
                .query((rs, n) -> new ImportRejectionResponse(rs.getInt(1), rs.getString(2), rs.getString(3)))
                .list();
    }

    private static ImportReport report(java.sql.ResultSet rs, List<ImportRejectionResponse> rejections)
            throws java.sql.SQLException {
        return new ImportReport(rs.getLong("id"), rs.getString("file_name"), rs.getString("file_type"),
                rs.getString("code"), rs.getObject("business_date", LocalDate.class), rs.getString("status"),
                rs.getInt("rows_read"), rs.getInt("rows_loaded"), rs.getInt("rows_duplicate"), rs.getInt("rows_updated"),
                rs.getInt("rows_rejected"), rs.getInt("transactions_loaded"), rs.getLong("duration_ms"),
                rs.getObject("imported_at", LocalDateTime.class), rs.getString("imported_by"), rs.getString("message"),
                rejections);
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
