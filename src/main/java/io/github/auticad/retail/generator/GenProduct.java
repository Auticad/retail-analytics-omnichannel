package io.github.auticad.retail.generator;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Articolo (modello) del catalogo generato. popularity è il peso relativo nelle vendite. */
public record GenProduct(long id, String sku, String name, long categoryId, String subcategory, String brand,
                         String season, LocalDate launchDate, BigDecimal listPrice, BigDecimal unitCost,
                         double popularity) {
}
