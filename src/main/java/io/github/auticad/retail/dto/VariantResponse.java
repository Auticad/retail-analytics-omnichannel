package io.github.auticad.retail.dto;

/** Variante di un articolo: taglia e colore, con SKU ed EAN-13. */
public record VariantResponse(Long id, Long productId, String sku, String ean, String size, String color) {
}
