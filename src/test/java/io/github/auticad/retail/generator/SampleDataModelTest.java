package io.github.auticad.retail.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Test unitario del modello, senza database: genera lo storico completo in memoria (pochi secondi)
 * e verifica i criteri di accettazione statistici della fase 3.
 */
class SampleDataModelTest {

    private static final LocalDate END = LocalDate.of(2026, 11, 21);
    /** Negozi a parità di perimetro: aperti prima del 2025 (esclusi MI03, CR01 e l'online). */
    private static final Set<Long> NOT_COMPARABLE = Set.of(5L, 9L, 13L);

    private static Stats stats;

    @BeforeAll
    static void generate() {
        stats = run(END);
    }

    static Stats run(LocalDate end) {
        Map<String, Long> categoryIds = new HashMap<>();
        Map<Long, String> names = new HashMap<>();
        for (int i = 0; i < CatalogFactory.CATEGORIES.size(); i++) {
            categoryIds.put(CatalogFactory.CATEGORIES.get(i), i + 1L);
            names.put(i + 1L, CatalogFactory.CATEGORIES.get(i));
        }
        CatalogFactory.Catalog catalog = CatalogFactory.build(20250101L, categoryIds);
        SampleDataModel model = new SampleDataModel(new GeneratorSettings(20250101L, LocalDate.of(2025, 1, 1), end, 1.0),
                stores(), catalog, names, 1);
        Stats result = new Stats();
        model.generate(result);
        return result;
    }

    /** Gli stessi negozi delle migrazioni V2 e V5. */
    static List<StoreProfile> stores() {
        return List.of(
                store(1, "MI01", 1200, "2018-03-15"), store(2, "MI02", 650, "2020-09-01"),
                store(3, "MB01", 800, "2019-05-20"), store(4, "MB02", 450, "2022-11-10"),
                store(5, "MI03", 500, "2025-09-01"), store(6, "BG01", 900, "2017-10-05"),
                store(7, "BS01", 850, "2019-02-12"), store(8, "BS02", 400, "2021-06-01"),
                store(9, "CR01", 350, "2026-03-02"), store(10, "TO01", 1100, "2016-04-18"),
                store(11, "TO02", 700, "2020-02-03"), store(12, "NO01", 450, "2023-09-25"),
                new StoreProfile(13, "WEB01", 0, LocalDate.of(2025, 1, 1), true));
    }

    private static StoreProfile store(long id, String code, int sqm, String opened) {
        return new StoreProfile(id, code, sqm, LocalDate.parse(opened), false);
    }

    @Test
    void catalogoDi2500ArticoliECirca12000VariantiConEanValidi() {
        assertThat(stats.products).isEqualTo(2_500);
        assertThat(stats.variants).isBetween(11_000L, 13_000L);
        assertThat(stats.invalidEans).isZero();
        assertThat(stats.eans).hasSize((int) stats.variants);
    }

    @Test
    void volumiNellOrdineDelMilioneEMezzoDiRighe() {
        assertThat(stats.lines).isBetween(1_400_000L, 2_000_000L);
        assertThat(stats.transactions).isBetween(800_000L, 1_200_000L);
    }

    @Test
    void crescitaAParitaDiNegoziFra4e5e6e5Percento() {
        double growth = stats.comparable.get(2026) / stats.comparable.get(2025) - 1;
        assertThat(growth).isBetween(0.045, 0.055);
    }

    @Test
    void conversioneInNegozioFra20e35Percento() {
        for (Map.Entry<Long, double[]> e : stats.storeTraffic.entrySet()) {
            double cr = e.getValue()[0] / e.getValue()[1];
            assertThat(cr).as("CR del negozio %d", e.getKey()).isBetween(0.20, 0.35);
        }
    }

    @Test
    void ilVentiPercentoDegliArticoliFaFraIl75el85PercentoDelFatturato() {
        double[] revenue = stats.productRevenue.clone();
        Arrays.sort(revenue);
        double total = Arrays.stream(revenue).sum();
        double top = 0;
        for (int i = 0; i < 500; i++) {
            top += revenue[revenue.length - 1 - i];
        }
        assertThat(top / total).isBetween(0.75, 0.85);
    }

    @Test
    void onlineIntornoAl10PercentoEScontrinoMedioCoerente() {
        double share = stats.onlineRevenue / (stats.onlineRevenue + stats.storeRevenue);
        assertThat(share).isBetween(0.08, 0.12);
        double storeTicket = stats.storeRevenue / stats.storeTransactions;
        assertThat(storeTicket).isBetween(45.0, 65.0);
        assertThat(stats.onlineRevenue / stats.onlineTransactions).isGreaterThan(storeTicket);
    }

    @Test
    void ogniScontrinoTornaConLeSueRighe() {
        assertThat(stats.ticketMismatches).isZero();
    }

    @Test
    void stessoSemeStessiDati() {
        Stats second = run(LocalDate.of(2025, 3, 31));
        Stats first = run(LocalDate.of(2025, 3, 31));
        assertThat(second.checksum).isEqualTo(first.checksum);
        assertThat(second.lines).isEqualTo(first.lines);
    }

    /** Raccoglie i numeri necessari ai controlli senza tenere in memoria le righe. */
    static final class Stats implements SampleDataSink {
        long products;
        long variants;
        long invalidEans;
        Set<String> eans = new HashSet<>();
        long transactions;
        long lines;
        long storeTransactions;
        long onlineTransactions;
        double storeRevenue;
        double onlineRevenue;
        double[] productRevenue = new double[CatalogFactory.PRODUCT_COUNT + 1];
        Map<Integer, Double> comparable = new HashMap<>();
        Map<Long, double[]> storeTraffic = new HashMap<>();
        long checksum = 17;
        long ticketMismatches;
        private BigDecimal pendingTotal;
        private BigDecimal linesTotal = BigDecimal.ZERO;

        @Override
        public void product(GenProduct product) {
            products++;
        }

        @Override
        public void variant(GenVariant variant) {
            variants++;
            eans.add(variant.ean());
            if (!Ean13.isValid(variant.ean())) {
                invalidEans++;
            }
        }

        @Override
        public void assortment(long storeId, long productId) {
        }

        @Override
        public void transaction(GenTransaction t) {
            closeTicket();
            transactions++;
            pendingTotal = t.totalAmount();
            if ("ONLINE".equals(t.channel())) {
                onlineTransactions++;
            } else {
                storeTransactions++;
                storeTraffic.computeIfAbsent(t.storeId(), k -> new double[2])[0]++;
            }
            checksum = checksum * 31 + t.number().hashCode();
        }

        @Override
        public void line(GenLine l) {
            lines++;
            linesTotal = linesTotal.add(l.amount());
            double amount = l.amount().doubleValue();
            productRevenue[(int) l.productId()] += amount;
            if (l.storeId() == 13) {
                onlineRevenue += amount;
            } else {
                storeRevenue += amount;
            }
            boolean samePeriod = l.saleDate().getDayOfYear() <= END.withYear(l.saleDate().getYear()).getDayOfYear();
            if (!NOT_COMPARABLE.contains(l.storeId()) && samePeriod) {
                comparable.merge(l.saleDate().getYear(), amount, Double::sum);
            }
            checksum = checksum * 31 + l.amount().hashCode() + l.variantId();
        }

        private void closeTicket() {
            if (pendingTotal != null && pendingTotal.compareTo(linesTotal) != 0) {
                ticketMismatches++;
            }
            linesTotal = BigDecimal.ZERO;
        }

        @Override
        public void traffic(long storeId, LocalDate date, int hour, int visitors) {
            storeTraffic.computeIfAbsent(storeId, k -> new double[2])[1] += visitors;
        }

        @Override
        public void webFunnel(LocalDate date, int sessions, int productViews, int addToCart, int checkouts,
                              int payments, int orders) {
            assertThat(sessions).isGreaterThanOrEqualTo(productViews);
            assertThat(productViews).isGreaterThanOrEqualTo(addToCart);
            assertThat(addToCart).isGreaterThanOrEqualTo(checkouts);
            assertThat(checkouts).isGreaterThanOrEqualTo(payments);
            assertThat(payments).isGreaterThanOrEqualTo(orders);
        }

        @Override
        public void target(long storeId, LocalDate month, BigDecimal amount) {
            closeTicket();
            pendingTotal = null;
        }
    }
}
