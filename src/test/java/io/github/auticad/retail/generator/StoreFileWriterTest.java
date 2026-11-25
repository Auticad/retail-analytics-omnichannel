package io.github.auticad.retail.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.auticad.retail.imports.CsvSupport;
import io.github.auticad.retail.imports.ImportFileType;
import io.github.auticad.retail.imports.SalesFileParser;
import io.github.auticad.retail.imports.SalesRow;
import io.github.auticad.retail.imports.StoreFileName;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Fase 8: i file del simulatore dei negozi. Si generano due giorni e si rileggono con il parser dell'import:
 * nessuno scarto e stessi totali del modello. Senza database.
 */
class StoreFileWriterTest {

    static final long SEED = 20250101L;
    static final LocalDate FROM = LocalDate.of(2026, 11, 22); // domenica
    static final LocalDate TO = LocalDate.of(2026, 11, 23);

    static CatalogFactory.Catalog catalog;
    static Map<Long, String> names;
    static final Map<String, String> files = new LinkedHashMap<>();

    @BeforeAll
    static void generate() {
        Map<String, Long> categoryIds = new HashMap<>();
        names = new HashMap<>();
        for (int i = 0; i < CatalogFactory.CATEGORIES.size(); i++) {
            categoryIds.put(CatalogFactory.CATEGORIES.get(i), i + 1L);
            names.put(i + 1L, CatalogFactory.CATEGORIES.get(i));
        }
        catalog = CatalogFactory.build(SEED, categoryIds);
        StoreFileWriter writer = new StoreFileWriter(SampleDataModelTest.stores(), catalog, files::put);
        model(FROM, TO).generateSales(FROM, TO, writer);
    }

    static SampleDataModel model(LocalDate from, LocalDate to) {
        return new SampleDataModel(new GeneratorSettings(SEED, from, to, 1.0), SampleDataModelTest.stores(), catalog,
                names, 1);
    }

    @Test
    void ventiseiFilePerGiorno() {
        // 13 vendite (12 negozi + online), 12 ingressi, 1 funnel
        assertThat(files).hasSize(52);
        assertThat(files.keySet()).contains("vendite_WEB01_20261122.csv", "funnel_WEB01_20261122.csv",
                "ingressi_TO01_20261123.csv").doesNotContain("ingressi_WEB01_20261122.csv");
        files.forEach((name, content) ->
                assertThat(content).as(name).startsWith(StoreFileName.parse(name).type().header() + "\r\n"));
    }

    @Test
    void ilParserDellImportNonScartaNullaEITotaliTornano() throws Exception {
        BigDecimal fromFiles = BigDecimal.ZERO;
        int rows = 0;
        for (Map.Entry<String, String> file : files.entrySet()) {
            StoreFileName name = StoreFileName.parse(file.getKey());
            if (name.type() != ImportFileType.VENDITE || !name.date().equals(FROM)) {
                continue;
            }
            List<String> lines = CsvSupport.lines(file.getValue());
            SalesFileParser.Result result = SalesFileParser.parse(lines.subList(1, lines.size()), name.date(),
                    "WEB01".equals(name.storeCode()));
            assertThat(result.rejections()).as(file.getKey()).isEmpty();
            for (SalesRow row : result.rows()) {
                fromFiles = fromFiles.add(row.amount());
                rows++;
            }
        }
        Totals model = new Totals();
        model(FROM, FROM).generateSales(FROM, FROM, model);
        assertThat(rows).isEqualTo(model.lines);
        assertThat(fromFiles).isEqualByComparingTo(model.revenue);
    }

    @Test
    void unGiornoDelloStoricoVieneRigeneratoIdentico() {
        LocalDate day = LocalDate.of(2025, 1, 10);
        Map<String, String> history = new HashMap<>();
        Map<String, String> again = new HashMap<>();
        // storico dal 1 gennaio: i file del 10 gennaio scritti durante la generazione completa
        model(LocalDate.of(2025, 1, 1), day).generateSales(LocalDate.of(2025, 1, 1), day,
                new StoreFileWriter(SampleDataModelTest.stores(), catalog, history::put));
        model(day, day).generateSales(day, day, new StoreFileWriter(SampleDataModelTest.stores(), catalog, again::put));
        assertThat(again).isNotEmpty();
        again.forEach((name, content) -> assertThat(history.get(name)).as(name).isEqualTo(content));
    }

    /** Righe e fatturato del modello, per il confronto con i file. */
    static final class Totals implements SampleDataSink {
        int lines;
        BigDecimal revenue = BigDecimal.ZERO;

        @Override
        public void line(GenLine line) {
            lines++;
            revenue = revenue.add(line.amount());
        }

        @Override
        public void product(GenProduct product) {
        }

        @Override
        public void variant(GenVariant variant) {
        }

        @Override
        public void assortment(long storeId, long productId) {
        }

        @Override
        public void transaction(GenTransaction transaction) {
        }

        @Override
        public void traffic(long storeId, LocalDate date, int hour, int visitors) {
        }

        @Override
        public void webFunnel(LocalDate date, int sessions, int productViews, int addToCart, int checkouts,
                              int payments, int orders) {
        }

        @Override
        public void target(long storeId, LocalDate month, BigDecimal amount) {
        }
    }
}
