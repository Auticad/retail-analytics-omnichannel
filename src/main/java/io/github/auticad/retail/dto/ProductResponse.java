package io.github.auticad.retail.dto;

import java.math.BigDecimal;

import io.github.auticad.retail.domain.Product;

/** brand e subcategory sono vuoti per gli articoli delle prime migrazioni. */
public record ProductResponse(Long id, String sku, String name, String category,
                              BigDecimal listPrice, BigDecimal unitCost, String brand, String subcategory) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(product.getId(), product.getSku(), product.getName(),
                product.getCategory().getName(), product.getListPrice(), product.getUnitCost(),
                product.getBrand(), product.getSubcategory());
    }
}
