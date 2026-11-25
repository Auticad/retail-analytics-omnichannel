package io.github.auticad.retail.generator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import io.github.auticad.retail.imports.CsvSupport;
import io.github.auticad.retail.imports.ImportFileType;
import io.github.auticad.retail.imports.StoreFileName;

/**
 * Fase 8: trasforma i dati di un giorno generati dal modello nei file che un negozio invierebbe la sera.
 * <ul>
 *   <li>{@code vendite_NEGOZIO_AAAAMMGG.csv}: una riga per articolo dello scontrino, anche vuoto (negozio chiuso);</li>
 *   <li>{@code ingressi_NEGOZIO_AAAAMMGG.csv}: ingressi per ora, solo negozi fisici;</li>
 *   <li>{@code funnel_WEB01_AAAAMMGG.csv}: contatori del sito, solo negozio online.</li>
 * </ul>
 * Il modello chiama prima {@link #transaction} e subito dopo {@link #line} per ogni riga dello scontrino:
 * il numero di riga si conta qui.
 */
public final class StoreFileWriter implements SampleDataSink {

    /** Destinazione dei file: la cartella da importare in produzione, una mappa in memoria nei test. */
    public interface Output {
        void write(String fileName, String content);
    }

    private static final String EOL = "\r\n";

    private final List<StoreProfile> stores;
    private final Map<Long, StoreProfile> storesById = new HashMap<>();
    private final Map<Long, String> eanByVariant = new HashMap<>();
    private final Output output;
    private final List<String> written = new ArrayList<>();

    private final Map<Long, StringBuilder> sales = new LinkedHashMap<>();
    private final Map<Long, TreeMap<Integer, Integer>> traffic = new HashMap<>();
    private int[] funnel;
    private GenTransaction current;
    private int lineNo;

    public StoreFileWriter(List<StoreProfile> stores, CatalogFactory.Catalog catalog, Output output) {
        this.stores = List.copyOf(stores);
        this.output = output;
        stores.forEach(s -> storesById.put(s.id(), s));
        catalog.variants().forEach(v -> eanByVariant.put(v.id(), v.ean()));
    }

    public List<String> written() {
        return List.copyOf(written);
    }

    @Override
    public void transaction(GenTransaction t) {
        current = t;
        lineNo = 0;
    }

    @Override
    public void line(GenLine l) {
        lineNo++;
        String number = current.number();
        String receipt = number.substring(number.lastIndexOf('-') + 1);
        StringBuilder sb = sales.computeIfAbsent(l.storeId(), id -> new StringBuilder());
        sb.append(receipt).append(';')
                .append(lineNo).append(';')
                .append(current.createdAt().format(CsvSupport.DATE_TIME)).append(';')
                .append(eanByVariant.get(l.variantId())).append(';')
                .append(l.quantity()).append(';')
                .append(CsvSupport.formatDecimal(l.listPrice())).append(';')
                .append(CsvSupport.formatDecimal(l.discountAmount().max(BigDecimal.ZERO))).append(';')
                .append("CASH".equals(current.paymentMethod()) ? "CONTANTI" : "CARTA").append(';')
                .append(current.registerCode())
                .append(EOL);
    }

    @Override
    public void traffic(long storeId, LocalDate date, int hour, int visitors) {
        traffic.computeIfAbsent(storeId, id -> new TreeMap<>()).put(hour, visitors);
    }

    @Override
    public void webFunnel(LocalDate date, int sessions, int productViews, int addToCart, int checkouts,
                          int payments, int orders) {
        funnel = new int[] {sessions, productViews, addToCart, checkouts, payments, orders};
    }

    /** Fine del giorno: un file per tipo e negozio aperto, anche vuoto se il negozio era chiuso. */
    @Override
    public void endOfDay(LocalDate date) {
        for (StoreProfile store : stores) {
            if (date.isBefore(store.openedOn())) {
                continue;
            }
            StringBuilder rows = sales.getOrDefault(store.id(), new StringBuilder());
            write(new StoreFileName(ImportFileType.VENDITE, store.code(), date), rows);
            if (store.online()) {
                if (funnel != null) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < funnel.length; i++) {
                        sb.append(i == 0 ? "" : ";").append(funnel[i]);
                    }
                    write(new StoreFileName(ImportFileType.FUNNEL, store.code(), date), sb.append(EOL));
                }
            } else {
                StringBuilder sb = new StringBuilder();
                traffic.getOrDefault(store.id(), new TreeMap<>())
                        .forEach((hour, visitors) -> sb.append(hour).append(';').append(visitors).append(EOL));
                write(new StoreFileName(ImportFileType.INGRESSI, store.code(), date), sb);
            }
        }
        sales.clear();
        traffic.clear();
        funnel = null;
    }

    private void write(StoreFileName name, StringBuilder rows) {
        output.write(name.fileName(), name.type().header() + EOL + rows);
        written.add(name.fileName());
    }

    // il catalogo, gli assortimenti e gli obiettivi non finiscono nei file dei negozi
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
    public void target(long storeId, LocalDate month, BigDecimal amount) {
    }
}
