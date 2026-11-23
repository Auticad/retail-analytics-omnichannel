package io.github.auticad.retail.generator;

/** Variante di un articolo: taglia e colore, con SKU ed EAN-13 propri. */
public record GenVariant(long id, long productId, String sku, String ean, String size, String color) {
}
