package io.github.auticad.retail.shop;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import io.github.auticad.retail.dto.CustomerRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** SQL della cassa e del negozio online: carrelli, clienti, pagamenti, eventi del funnel. */
@Repository
public class ShopRepository {

    private final JdbcClient jdbc;

    public ShopRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record StoreRow(long id, String code, String channel, boolean active, LocalDate openedOn) {
    }

    record ProductRow(long id, String sku, String name, BigDecimal listPrice, BigDecimal unitCost) {
    }

    record VariantRow(long id, long productId, String size, String color) {
    }

    record CheckoutRow(String id, long storeId, String storeCode, String channel, LocalDateTime createdAt,
                       String registerCode, String operatorCode, Long customerId, String webSessionId,
                       BigDecimal totalAmount, String status, Long transactionId,
                       Long terminalId, String terminalCode, LocalDateTime expiresAt) {
    }

    /** Terminale POS di un negozio fisico (fase 12): uno per negozio. */
    record TerminalRow(long id, String code, long storeId, boolean active) {
    }

    record LineRow(int lineNo, long productId, Long variantId, String sku, String name, String size, String color,
                   int quantity, BigDecimal listPrice, BigDecimal unitPrice, BigDecimal amount, BigDecimal costAmount,
                   BigDecimal discountAmount, String priceReason) {
    }

    record PaymentRow(String method, String outcome, BigDecimal cashReceived, BigDecimal changeGiven,
                      String declineReason) {
    }

    // ---------------------------------------------------------------- anagrafiche

    Optional<StoreRow> findStore(long id) {
        return jdbc.sql("SELECT id, code, channel, active, opened_on FROM store WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> new StoreRow(rs.getLong("id"), rs.getString("code"), rs.getString("channel"),
                        rs.getBoolean("active"), rs.getObject("opened_on", LocalDate.class)))
                .optional();
    }

    Optional<StoreRow> findOnlineStore() {
        return jdbc.sql("SELECT id, code, channel, active, opened_on FROM store WHERE channel = 'ONLINE' ORDER BY id LIMIT 1")
                .query((rs, n) -> new StoreRow(rs.getLong("id"), rs.getString("code"), rs.getString("channel"),
                        rs.getBoolean("active"), rs.getObject("opened_on", LocalDate.class)))
                .optional();
    }

    Optional<ProductRow> findProduct(long id) {
        return jdbc.sql("SELECT id, sku, name, list_price, unit_cost FROM product WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> new ProductRow(rs.getLong("id"), rs.getString("sku"), rs.getString("name"),
                        rs.getBigDecimal("list_price"), rs.getBigDecimal("unit_cost")))
                .optional();
    }

    Optional<VariantRow> findVariant(long id) {
        return jdbc.sql("SELECT id, product_id, size_label, color FROM product_variant WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> new VariantRow(rs.getLong("id"), rs.getLong("product_id"),
                        rs.getString("size_label"), rs.getString("color")))
                .optional();
    }

    Optional<VariantRow> firstVariant(long productId) {
        return jdbc.sql("""
                SELECT id, product_id, size_label, color FROM product_variant
                WHERE product_id = :productId ORDER BY id LIMIT 1""")
                .param("productId", productId)
                .query((rs, n) -> new VariantRow(rs.getLong("id"), rs.getLong("product_id"),
                        rs.getString("size_label"), rs.getString("color")))
                .optional();
    }

    boolean inAssortment(long storeId, long productId) {
        Integer count = jdbc.sql("SELECT COUNT(*) FROM store_assortment WHERE store_id = :s AND product_id = :p")
                .param("s", storeId)
                .param("p", productId)
                .query(Integer.class)
                .single();
        return count > 0;
    }

    // ---------------------------------------------------------------- clienti

    long insertOnlineCustomer(CustomerRequest c, LocalDateTime now) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO customer (first_name, last_name, email, address_line, postal_code, city, province,
                                      privacy_consent, created_at)
                VALUES (:first, :last, :email, :address, :cap, :city, :province, :consent, :now)""")
                .param("first", c.firstName().trim())
                .param("last", c.lastName().trim())
                .param("email", c.email().trim().toLowerCase())
                .param("address", c.addressLine().trim())
                .param("cap", c.postalCode().trim())
                .param("city", c.city().trim())
                .param("province", c.province().trim().toUpperCase())
                .param("consent", Boolean.TRUE.equals(c.privacyConsent()))
                .param("now", now)
                .update(keys);
        return keys.getKey().longValue();
    }

    long loyaltyCustomer(String card, LocalDateTime now) {
        Optional<Long> existing = jdbc.sql("SELECT id FROM customer WHERE loyalty_card = :card")
                .param("card", card)
                .query(Long.class)
                .optional();
        if (existing.isPresent()) {
            return existing.get();
        }
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.sql("INSERT INTO customer (loyalty_card, privacy_consent, created_at) VALUES (:card, 0, :now)")
                .param("card", card)
                .param("now", now)
                .update(keys);
        return keys.getKey().longValue();
    }

    // ---------------------------------------------------------------- carrello

    /** terminalId e expiresAt valgono solo per il pagamento col terminale (fase 12); altrimenti null. */
    void insertCheckout(String id, long storeId, String channel, LocalDateTime createdAt, String register,
                        String operator, Long customerId, String sessionId, BigDecimal total,
                        Long terminalId, LocalDateTime expiresAt) {
        jdbc.sql("""
                INSERT INTO checkout (id, store_id, channel, business_date, created_at, register_code, operator_code,
                                      customer_id, web_session_id, total_amount, status, updated_at,
                                      terminal_id, expires_at)
                VALUES (:id, :storeId, :channel, :day, :createdAt, :register, :operator,
                        :customerId, :sessionId, :total, 'PENDING', :createdAt,
                        :terminalId, :expiresAt)""")
                .param("id", id)
                .param("storeId", storeId)
                .param("channel", channel)
                .param("day", createdAt.toLocalDate())
                .param("createdAt", createdAt)
                .param("register", register)
                .param("operator", operator)
                .param("customerId", customerId)
                .param("sessionId", sessionId)
                .param("total", total)
                .param("terminalId", terminalId)
                .param("expiresAt", expiresAt)
                .update();
    }

    void insertCheckoutLine(String checkoutId, LineRow line) {
        jdbc.sql("""
                INSERT INTO checkout_line (checkout_id, line_no, product_id, variant_id, quantity, list_price,
                                           unit_price, amount, cost_amount, discount_amount, price_reason)
                VALUES (:checkoutId, :lineNo, :productId, :variantId, :quantity, :listPrice,
                        :unitPrice, :amount, :cost, :discount, :reason)""")
                .param("checkoutId", checkoutId)
                .param("lineNo", line.lineNo())
                .param("productId", line.productId())
                .param("variantId", line.variantId())
                .param("quantity", line.quantity())
                .param("listPrice", line.listPrice())
                .param("unitPrice", line.unitPrice())
                .param("amount", line.amount())
                .param("cost", line.costAmount())
                .param("discount", line.discountAmount())
                .param("reason", line.priceReason())
                .update();
    }

    private static final String SELECT_CHECKOUT = """
            SELECT c.id, c.store_id, s.code AS store_code, c.channel, c.created_at, c.register_code,
                   c.operator_code, c.customer_id, c.web_session_id, c.total_amount, c.status, c.transaction_id,
                   c.terminal_id, t.code AS terminal_code, c.expires_at
            FROM checkout c
            JOIN store s ON s.id = c.store_id
            LEFT JOIN pos_terminal t ON t.id = c.terminal_id
            WHERE c.id = :id""";

    Optional<CheckoutRow> findCheckout(String id) {
        return checkout(SELECT_CHECKOUT, id);
    }

    /** SELECT ... FOR UPDATE: due notifiche contemporanee dello stesso pagamento vengono servite in fila. */
    Optional<CheckoutRow> lockCheckout(String id) {
        // OF c: si blocca solo la riga del carrello, non quella del terminale
        return checkout(SELECT_CHECKOUT + " FOR UPDATE OF c", id);
    }

    private Optional<CheckoutRow> checkout(String sql, String id) {
        return jdbc.sql(sql)
                .param("id", id)
                .query((rs, n) -> new CheckoutRow(rs.getString("id"), rs.getLong("store_id"),
                        rs.getString("store_code"), rs.getString("channel"),
                        rs.getObject("created_at", LocalDateTime.class), rs.getString("register_code"),
                        rs.getString("operator_code"), rs.getObject("customer_id", Long.class),
                        rs.getString("web_session_id"), rs.getBigDecimal("total_amount"), rs.getString("status"),
                        rs.getObject("transaction_id", Long.class), rs.getObject("terminal_id", Long.class),
                        rs.getString("terminal_code"), rs.getObject("expires_at", LocalDateTime.class)))
                .optional();
    }

    List<LineRow> checkoutLines(String checkoutId) {
        return jdbc.sql("""
                SELECT l.line_no, l.product_id, l.variant_id, p.sku, p.name, v.size_label, v.color, l.quantity,
                       l.list_price, l.unit_price, l.amount, l.cost_amount, l.discount_amount, l.price_reason
                FROM checkout_line l
                JOIN product p ON p.id = l.product_id
                LEFT JOIN product_variant v ON v.id = l.variant_id
                WHERE l.checkout_id = :id
                ORDER BY l.line_no""")
                .param("id", checkoutId)
                .query((rs, n) -> new LineRow(rs.getInt("line_no"), rs.getLong("product_id"),
                        rs.getObject("variant_id", Long.class), rs.getString("sku"), rs.getString("name"),
                        rs.getString("size_label"), rs.getString("color"), rs.getInt("quantity"),
                        rs.getBigDecimal("list_price"), rs.getBigDecimal("unit_price"), rs.getBigDecimal("amount"),
                        rs.getBigDecimal("cost_amount"), rs.getBigDecimal("discount_amount"),
                        rs.getString("price_reason")))
                .list();
    }

    void updateCheckout(String id, String status, Long transactionId, LocalDateTime now) {
        jdbc.sql("UPDATE checkout SET status = :status, transaction_id = :tx, updated_at = :now WHERE id = :id")
                .param("status", status)
                .param("tx", transactionId)
                .param("now", now)
                .param("id", id)
                .update();
    }

    Optional<String> transactionNumber(long transactionId) {
        return jdbc.sql("SELECT transaction_number FROM sales_transaction WHERE id = :id")
                .param("id", transactionId)
                .query(String.class)
                .optional();
    }

    // ---------------------------------------------------------------- terminale POS (fase 12)

    Optional<TerminalRow> findTerminalByStore(long storeId) {
        return jdbc.sql("SELECT id, code, store_id, active FROM pos_terminal WHERE store_id = :s")
                .param("s", storeId)
                .query((rs, n) -> new TerminalRow(rs.getLong("id"), rs.getString("code"), rs.getLong("store_id"),
                        rs.getBoolean("active")))
                .optional();
    }

    /** Blocca la riga del terminale fino al termine della transazione: due carrelli sullo stesso terminale in fila. */
    void lockTerminal(long terminalId) {
        jdbc.sql("SELECT id FROM pos_terminal WHERE id = :id FOR UPDATE")
                .param("id", terminalId)
                .query(Long.class)
                .optional();
    }

    /** Scadenza pigra: i carrelli del terminale in attesa oltre la scadenza diventano EXPIRED (nessun pagamento). */
    int expireStale(long terminalId, LocalDateTime now) {
        return jdbc.sql("""
                UPDATE checkout SET status = 'EXPIRED', updated_at = :now
                WHERE terminal_id = :t AND status = 'PENDING' AND expires_at < :now""")
                .param("t", terminalId)
                .param("now", now)
                .update();
    }

    /** Come {@link #expireStale} ma per un solo carrello: è quello che la cassa controlla mentre aspetta. */
    int expireIfDue(String checkoutId, LocalDateTime now) {
        return jdbc.sql("""
                UPDATE checkout SET status = 'EXPIRED', updated_at = :now
                WHERE id = :id AND terminal_id IS NOT NULL AND status = 'PENDING' AND expires_at < :now""")
                .param("id", checkoutId)
                .param("now", now)
                .update();
    }

    int pendingOnTerminal(long terminalId) {
        return jdbc.sql("SELECT COUNT(*) FROM checkout WHERE terminal_id = :t AND status = 'PENDING'")
                .param("t", terminalId)
                .query(Integer.class)
                .single();
    }

    /** La richiesta non è arrivata al terminale: il carrello in attesa si chiude senza pagamento. */
    int cancelPending(String checkoutId, LocalDateTime now) {
        return jdbc.sql("""
                UPDATE checkout SET status = 'CANCELLED', updated_at = :now
                WHERE id = :id AND status = 'PENDING'""")
                .param("id", checkoutId)
                .param("now", now)
                .update();
    }

    /** Esito del terminale: method resta CARD; terminale, modalità, codice e PIN stanno nelle colonne della V10. */
    void insertPosPayment(String checkoutId, Long transactionId, long terminalId, PosContract.Result result,
                          LocalDateTime now) {
        jdbc.sql("""
                INSERT INTO payment (checkout_id, transaction_id, method, amount, outcome, provider_reference,
                                     decline_reason, terminal_id, read_mode, auth_code, pin_verified, created_at)
                VALUES (:checkoutId, :tx, 'CARD', :amount, :outcome, :reference, :reason,
                        :terminalId, :readMode, :authCode, :pin, :now)""")
                .param("checkoutId", checkoutId)
                .param("tx", transactionId)
                .param("amount", result.amount())
                .param("outcome", result.outcome())
                .param("reference", result.providerReference())
                .param("reason", result.declineReason())
                .param("terminalId", terminalId)
                .param("readMode", result.readMode())
                .param("authCode", result.authCode())
                .param("pin", result.pinVerified())
                .param("now", now)
                .update();
    }

    // ---------------------------------------------------------------- pagamenti

    void insertPayment(String checkoutId, Long transactionId, String method, BigDecimal amount, String outcome,
                       String providerReference, String declineReason, BigDecimal cashReceived,
                       BigDecimal changeGiven, LocalDateTime now) {
        jdbc.sql("""
                INSERT INTO payment (checkout_id, transaction_id, method, amount, outcome, provider_reference,
                                     decline_reason, cash_received, change_given, created_at)
                VALUES (:checkoutId, :tx, :method, :amount, :outcome, :reference, :reason, :cash, :change, :now)""")
                .param("checkoutId", checkoutId)
                .param("tx", transactionId)
                .param("method", method)
                .param("amount", amount)
                .param("outcome", outcome)
                .param("reference", providerReference)
                .param("reason", declineReason)
                .param("cash", cashReceived)
                .param("change", changeGiven)
                .param("now", now)
                .update();
    }

    boolean paymentExists(String providerReference) {
        Integer count = jdbc.sql("SELECT COUNT(*) FROM payment WHERE provider_reference = :ref")
                .param("ref", providerReference)
                .query(Integer.class)
                .single();
        return count > 0;
    }

    Optional<PaymentRow> lastPayment(String checkoutId) {
        return jdbc.sql("""
                SELECT method, outcome, cash_received, change_given, decline_reason
                FROM payment WHERE checkout_id = :id ORDER BY id DESC LIMIT 1""")
                .param("id", checkoutId)
                .query((rs, n) -> new PaymentRow(rs.getString("method"), rs.getString("outcome"),
                        rs.getBigDecimal("cash_received"), rs.getBigDecimal("change_given"),
                        rs.getString("decline_reason")))
                .optional();
    }

    // ---------------------------------------------------------------- funnel online

    /** INSERT IGNORE: la sessione nasce con il primo evento e gli eventi successivi la ritrovano. */
    void ensureSession(String sessionId, LocalDateTime now, String userAgent) {
        jdbc.sql("""
                INSERT IGNORE INTO web_session (id, started_at, business_date, user_agent)
                VALUES (:id, :now, :day, :ua)""")
                .param("id", sessionId)
                .param("now", now)
                .param("day", now.toLocalDate())
                .param("ua", userAgent == null ? null : userAgent.substring(0, Math.min(200, userAgent.length())))
                .update();
    }

    void insertEvent(String sessionId, String type, Long productId, LocalDateTime now) {
        jdbc.sql("""
                INSERT INTO web_event (session_id, event_type, product_id, occurred_at)
                VALUES (:session, :type, :product, :now)""")
                .param("session", sessionId)
                .param("type", type)
                .param("product", productId)
                .param("now", now)
                .update();
    }
}
