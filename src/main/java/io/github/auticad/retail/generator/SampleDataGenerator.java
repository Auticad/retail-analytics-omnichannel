package io.github.auticad.retail.generator;

import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Genera i dati di esempio al primo avvio nel profilo di sviluppo (retail.generator.enabled=true,
 * impostato in application-dev.properties). Nei test resta spento: lo attivano solo i test del generatore.
 *
 * <p>Sostituisce i dati di esempio delle migrazioni V2-V3 con il catalogo e lo storico realistici.
 * Una riga in sample_data_run segna che la generazione è avvenuta: agli avvii successivi non si
 * rigenera nulla, a meno di retail.generator.force=true.
 */
@Component
@Order(2)
public class SampleDataGenerator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SampleDataGenerator.class);

    /** Tabelle svuotate prima della generazione, figlie prima delle madri. */
    private static final List<String> TABLES_TO_CLEAR = List.of(
            "assortment_proposal", "season_balance", "sales_return", "stock_snapshot", "web_event", "web_session", "payment", "checkout_line", "checkout",
            "sale", "sales_transaction", "customer", "monthly_target", "store_traffic", "web_funnel_daily", "store_assortment",
            "product_variant", "product");

    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final long seed;
    private final String startDate;
    private final String endDate;
    private final double scale;
    private final boolean force;

    public SampleDataGenerator(JdbcTemplate jdbc,
                               @Value("${retail.generator.enabled:false}") boolean enabled,
                               @Value("${retail.generator.seed:20250101}") long seed,
                               @Value("${retail.generator.start-date:2025-01-01}") String startDate,
                               @Value("${retail.generator.end-date:}") String endDate,
                               @Value("${retail.generator.scale:1.0}") double scale,
                               @Value("${retail.generator.force:false}") boolean force) {
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.seed = seed;
        this.startDate = startDate;
        this.endDate = endDate;
        this.scale = scale;
        this.force = force;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        Integer runs = jdbc.queryForObject("SELECT COUNT(*) FROM sample_data_run", Integer.class);
        if (runs != null && runs > 0 && !force) {
            log.info("Dati di esempio già generati: nessuna azione (retail.generator.force=true per rigenerarli)");
            return;
        }
        generate();
    }

    /** Svuota le tabelle dei dati di esempio e le riempie di nuovo. Restituisce le righe di vendita. */
    public synchronized long generate() {
        LocalDate end = endDate == null || endDate.isBlank() ? LocalDate.now().minusDays(1) : LocalDate.parse(endDate);
        GeneratorSettings settings = new GeneratorSettings(seed, LocalDate.parse(startDate), end, scale);
        long started = System.currentTimeMillis();
        log.info("Generazione dei dati di esempio dal {} al {} (scala {}): richiede alcuni minuti",
                settings.startDate(), settings.endDate(), settings.scale());

        clearTables();
        Map<String, Long> categoryIds = ensureCategories();
        Map<Long, String> categoryNames = new HashMap<>();
        categoryIds.forEach((name, id) -> categoryNames.put(id, name));
        List<StoreProfile> stores = loadStores();

        CatalogFactory.Catalog catalog = CatalogFactory.build(seed, categoryIds);
        SampleDataModel model = new SampleDataModel(settings, stores, catalog, categoryNames, 1);
        JdbcSampleDataWriter writer = new JdbcSampleDataWriter(jdbc);
        model.generate(writer);
        writer.flush();

        jdbc.update("""
                INSERT INTO sample_data_run (seed, scale, start_date, end_date, transactions, sale_rows, generated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                seed, scale, settings.startDate(), settings.endDate(), writer.transactionCount(), writer.lineCount(),
                LocalDateTime.now());
        log.info("Dati di esempio generati in {} s: {} articoli, {} scontrini, {} righe di vendita",
                (System.currentTimeMillis() - started) / 1000, catalog.products().size(),
                writer.transactionCount(), writer.lineCount());
        return writer.lineCount();
    }

    /** TRUNCATE è immediato e azzera i contatori AUTO_INCREMENT; serve disattivare i vincoli sulla connessione. */
    private void clearTables() {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET FOREIGN_KEY_CHECKS = 0");
                try {
                    for (String table : TABLES_TO_CLEAR) {
                        statement.execute("TRUNCATE TABLE " + table);
                    }
                } finally {
                    statement.execute("SET FOREIGN_KEY_CHECKS = 1");
                }
            }
            return null;
        });
    }

    /** Negozi attivi, nell'ordine dei loro identificativi. Usato anche dal generatore dei file CSV (fase 8). */
    List<StoreProfile> loadStores() {
        return jdbc.query("""
                SELECT id, code, sqm, opened_on, channel FROM store WHERE active = 1 ORDER BY id""",
                (rs, n) -> new StoreProfile(rs.getLong("id"), rs.getString("code"), rs.getInt("sqm"),
                        rs.getObject("opened_on", LocalDate.class), "ONLINE".equals(rs.getString("channel"))));
    }

    Map<String, Long> ensureCategories() {
        for (String name : CatalogFactory.CATEGORIES) {
            jdbc.update("INSERT IGNORE INTO category (name) VALUES (?)", name);
        }
        Map<String, Long> ids = new HashMap<>();
        jdbc.query("SELECT id, name FROM category", rs -> {
            ids.put(rs.getString("name"), rs.getLong("id"));
        });
        return ids;
    }
}
