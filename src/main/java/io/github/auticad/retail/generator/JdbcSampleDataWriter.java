package io.github.auticad.retail.generator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Scrive i dati generati con inserimenti a blocchi (batch JDBC). Con rewriteBatchedStatements=true
 * nell'URL il driver MySQL trasforma ogni blocco in un'unica INSERT a più righe: è ciò che porta
 * il caricamento di quasi due milioni di righe da ore a pochi minuti.
 *
 * <p>I blocchi vengono svuotati sempre nello stesso ordine (articoli, varianti, assortimenti, scontrini,
 * righe...), così le chiavi esterne trovano già le righe a cui puntano.
 */
public class JdbcSampleDataWriter implements SampleDataSink {

    private static final int BATCH_SIZE = 5_000;

    private static final String INSERT_PRODUCT = """
            INSERT INTO product (id, sku, name, category_id, list_price, unit_cost, brand, subcategory,
                                 season, launch_date, status)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ATTIVO')""";
    private static final String INSERT_VARIANT = """
            INSERT INTO product_variant (id, product_id, sku, ean, size_label, color) VALUES (?, ?, ?, ?, ?, ?)""";
    private static final String INSERT_ASSORTMENT = "INSERT INTO store_assortment (store_id, product_id) VALUES (?, ?)";
    private static final String INSERT_TRANSACTION = """
            INSERT INTO sales_transaction (id, store_id, channel, transaction_number, business_date, created_at,
                                           register_code, operator_code, payment_method, status, source,
                                           units, total_amount)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'COMPLETED', 'SEED', ?, ?)""";
    private static final String INSERT_LINE = """
            INSERT INTO sale (sale_date, store_id, product_id, quantity, unit_price, amount, cost_amount,
                              transaction_id, variant_id, list_price, discount_amount)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""";
    private static final String INSERT_TRAFFIC = """
            INSERT INTO store_traffic (store_id, business_date, hour_of_day, visitors) VALUES (?, ?, ?, ?)""";
    private static final String INSERT_FUNNEL = """
            INSERT INTO web_funnel_daily (business_date, sessions, product_views, add_to_cart, checkouts,
                                          payments, orders)
            VALUES (?, ?, ?, ?, ?, ?, ?)""";
    private static final String INSERT_TARGET = """
            INSERT INTO monthly_target (store_id, target_month, target_amount) VALUES (?, ?, ?)""";

    private final JdbcTemplate jdbc;
    private final List<Object[]> products = new ArrayList<>();
    private final List<Object[]> variants = new ArrayList<>();
    private final List<Object[]> assortment = new ArrayList<>();
    private final List<Object[]> transactions = new ArrayList<>();
    private final List<Object[]> lines = new ArrayList<>();
    private final List<Object[]> traffic = new ArrayList<>();
    private final List<Object[]> funnel = new ArrayList<>();
    private final List<Object[]> targets = new ArrayList<>();
    private long transactionCount;
    private long lineCount;
    private int pending;

    public JdbcSampleDataWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void product(GenProduct p) {
        add(products, new Object[] {p.id(), p.sku(), p.name(), p.categoryId(), p.listPrice(), p.unitCost(),
                p.brand(), p.subcategory(), p.season(), p.launchDate()});
    }

    @Override
    public void variant(GenVariant v) {
        add(variants, new Object[] {v.id(), v.productId(), v.sku(), v.ean(), v.size(), v.color()});
    }

    @Override
    public void assortment(long storeId, long productId) {
        add(assortment, new Object[] {storeId, productId});
    }

    @Override
    public void transaction(GenTransaction t) {
        transactionCount++;
        add(transactions, new Object[] {t.id(), t.storeId(), t.channel(), t.number(), t.businessDate(),
                t.createdAt(), t.registerCode(), t.operatorCode(), t.paymentMethod(), t.units(), t.totalAmount()});
    }

    @Override
    public void line(GenLine l) {
        lineCount++;
        add(lines, new Object[] {l.saleDate(), l.storeId(), l.productId(), l.quantity(), l.unitPrice(), l.amount(),
                l.costAmount(), l.transactionId(), l.variantId(), l.listPrice(), l.discountAmount()});
    }

    @Override
    public void traffic(long storeId, LocalDate date, int hour, int visitors) {
        add(traffic, new Object[] {storeId, date, hour, visitors});
    }

    @Override
    public void webFunnel(LocalDate date, int sessions, int productViews, int addToCart, int checkouts,
                          int payments, int orders) {
        add(funnel, new Object[] {date, sessions, productViews, addToCart, checkouts, payments, orders});
    }

    @Override
    public void target(long storeId, LocalDate month, BigDecimal amount) {
        add(targets, new Object[] {storeId, month, amount});
    }

    private void add(List<Object[]> buffer, Object[] row) {
        buffer.add(row);
        if (++pending >= BATCH_SIZE) {
            flush();
        }
    }

    /** Svuota tutti i blocchi nell'ordine imposto dalle chiavi esterne. */
    public void flush() {
        write(INSERT_PRODUCT, products);
        write(INSERT_VARIANT, variants);
        write(INSERT_ASSORTMENT, assortment);
        write(INSERT_TRANSACTION, transactions);
        write(INSERT_LINE, lines);
        write(INSERT_TRAFFIC, traffic);
        write(INSERT_FUNNEL, funnel);
        write(INSERT_TARGET, targets);
        pending = 0;
    }

    private void write(String sql, List<Object[]> rows) {
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(sql, rows);
            rows.clear();
        }
    }

    public long transactionCount() {
        return transactionCount;
    }

    public long lineCount() {
        return lineCount;
    }
}
