package io.github.auticad.retail.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/**
 * Scrittura di scontrini e righe con SQL esplicito, condivisa da cassa Thymeleaf, API e negozio online.
 * Il numero dello scontrino è NEGOZIO-AAAAMMGG-Pnnnn (cassa e API) o NEGOZIO-AAAAMMGG-Snnnn (simulatore).
 */
@Repository
public class TransactionWriter {

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final JdbcClient jdbc;

    public TransactionWriter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Dati di un nuovo scontrino; source vale POS (cassa) o SHOP (simulatore). */
    public record NewTransaction(Long storeId, String storeCode, String channel, LocalDateTime createdAt,
                                 String registerCode, String operatorCode, Long customerId,
                                 String paymentMethod, String source, int units, BigDecimal totalAmount) {
    }

    public record CreatedTransaction(long id, String number) {
    }

    /** Riga di vendita da scrivere nella tabella sale. */
    public record NewLine(long productId, Long variantId, int quantity, BigDecimal listPrice, BigDecimal unitPrice,
                          BigDecimal amount, BigDecimal costAmount, BigDecimal discountAmount, String priceReason) {
    }

    public CreatedTransaction insert(NewTransaction t) {
        LocalDate day = t.createdAt().toLocalDate();
        String prefix = t.storeCode() + "-" + day.format(DAY) + "-" + ("SHOP".equals(t.source()) ? "S" : "P");
        Integer existing = jdbc.sql("SELECT COUNT(*) FROM sales_transaction WHERE transaction_number LIKE :prefix")
                .param("prefix", prefix + "%")
                .query(Integer.class)
                .single();
        String number = prefix + String.format("%04d", existing + 1);

        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO sales_transaction (store_id, channel, transaction_number, business_date, created_at,
                                               register_code, operator_code, customer_id, payment_method, status,
                                               source, units, total_amount)
                VALUES (:storeId, :channel, :number, :day, :createdAt, :register, :operator, :customerId,
                        :payment, 'COMPLETED', :source, :units, :total)
                """)
                .param("storeId", t.storeId())
                .param("channel", t.channel())
                .param("number", number)
                .param("day", day)
                .param("createdAt", t.createdAt())
                .param("register", t.registerCode())
                .param("operator", t.operatorCode())
                .param("customerId", t.customerId())
                .param("payment", t.paymentMethod())
                .param("source", t.source())
                .param("units", t.units())
                .param("total", t.totalAmount())
                .update(keys);
        return new CreatedTransaction(keys.getKey().longValue(), number);
    }

    public void insertLine(long transactionId, LocalDate saleDate, long storeId, NewLine line) {
        jdbc.sql("""
                INSERT INTO sale (sale_date, store_id, product_id, quantity, unit_price, amount, cost_amount,
                                  transaction_id, variant_id, list_price, discount_amount, price_reason)
                VALUES (:day, :storeId, :productId, :quantity, :unitPrice, :amount, :cost,
                        :transactionId, :variantId, :listPrice, :discount, :reason)
                """)
                .param("day", saleDate)
                .param("storeId", storeId)
                .param("productId", line.productId())
                .param("quantity", line.quantity())
                .param("unitPrice", line.unitPrice())
                .param("amount", line.amount())
                .param("cost", line.costAmount())
                .param("transactionId", transactionId)
                .param("variantId", line.variantId())
                .param("listPrice", line.listPrice())
                .param("discount", line.discountAmount())
                .param("reason", line.priceReason())
                .update();
    }

    /** Prima variante dell'articolo: la cassa Thymeleaf non chiede taglia e colore. */
    public Optional<Long> firstVariantId(Long productId) {
        return jdbc.sql("SELECT id FROM product_variant WHERE product_id = :productId ORDER BY id LIMIT 1")
                .param("productId", productId)
                .query(Long.class)
                .optional();
    }
}
