package io.github.auticad.retail.generator;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Destinazione dei dati generati. Il modello non sa nulla di database: in produzione la destinazione
 * è JdbcSampleDataWriter, nei test unitari un contatore in memoria che verifica le statistiche.
 */
public interface SampleDataSink {

    void product(GenProduct product);

    void variant(GenVariant variant);

    void assortment(long storeId, long productId);

    void transaction(GenTransaction transaction);

    void line(GenLine line);

    void traffic(long storeId, LocalDate date, int hour, int visitors);

    void webFunnel(LocalDate date, int sessions, int productViews, int addToCart, int checkouts,
                   int payments, int orders);

    void target(long storeId, LocalDate month, BigDecimal amount);

    /** Chiamato alla fine di ogni giorno generato: punto naturale per svuotare i batch. */
    default void endOfDay(LocalDate date) {
    }
}
