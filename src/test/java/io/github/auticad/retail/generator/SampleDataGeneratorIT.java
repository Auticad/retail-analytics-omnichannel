package io.github.auticad.retail.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.auticad.retail.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Generatore su MySQL reale, in scala ridotta: un mese di dati al 5% dei volumi.
 * All'avvio del contesto il generatore gira da solo (retail.generator.enabled=true).
 */
@SpringBootTest(properties = {
        "retail.generator.enabled=true",
        "retail.generator.start-date=2026-10-01",
        "retail.generator.end-date=2026-10-31",
        "retail.generator.scale=0.05"
})
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class SampleDataGeneratorIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SampleDataGenerator generator;

    @Test
    void ilCatalogoEIlPrimoMeseSonoCaricati() {
        assertThat(count("SELECT COUNT(*) FROM product")).isEqualTo(2_500);
        assertThat(count("SELECT COUNT(*) FROM product_variant")).isBetween(11_000L, 13_000L);
        assertThat(count("SELECT COUNT(*) FROM sales_transaction")).isPositive();
        assertThat(count("SELECT COUNT(*) FROM sales_transaction WHERE channel = 'ONLINE'")).isPositive();
        assertThat(count("SELECT COUNT(*) FROM store_traffic")).isPositive();
        assertThat(count("SELECT COUNT(*) FROM web_funnel_daily")).isEqualTo(31);
        assertThat(count("SELECT COUNT(*) FROM monthly_target WHERE YEAR(target_month) = 2027")).isPositive();
        assertThat(count("SELECT COUNT(*) FROM sample_data_run")).isPositive();
    }

    @Test
    void ogniRigaHaLoScontrinoEGliImportiTornano() {
        assertThat(count("""
                SELECT COUNT(*) FROM sale s LEFT JOIN sales_transaction t ON t.id = s.transaction_id
                WHERE t.id IS NULL""")).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM sales_transaction t
                JOIN (SELECT transaction_id, SUM(amount) AS total, SUM(quantity) AS units
                      FROM sale GROUP BY transaction_id) x ON x.transaction_id = t.id
                WHERE x.total <> t.total_amount OR x.units <> t.units""")).isZero();
        // ogni EAN rispetta la cifra di controllo
        List<String> eans = jdbc.queryForList("SELECT ean FROM product_variant", String.class);
        assertThat(eans).allMatch(Ean13::isValid);
    }

    @Test
    void dueGenerazioniProduconoGliStessiDati() {
        String checksum = checksum();
        generator.generate();
        assertThat(checksum()).isEqualTo(checksum);
    }

    private String checksum() {
        return jdbc.queryForObject("""
                SELECT CONCAT(COUNT(*), '|', SUM(amount), '|', SUM(quantity), '|', MAX(transaction_id), '|',
                              SUM(variant_id))
                FROM sale""", String.class);
    }

    private long count(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0 : value;
    }
}
