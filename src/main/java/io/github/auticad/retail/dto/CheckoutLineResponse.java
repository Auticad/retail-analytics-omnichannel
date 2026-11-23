package io.github.auticad.retail.dto;

import java.math.BigDecimal;

public record CheckoutLineResponse(Long productId, Long variantId, String sku, String name, String size,
                                   String color, Integer quantity, BigDecimal listPrice, BigDecimal unitPrice,
                                   BigDecimal amount, BigDecimal discountAmount, String priceReason) {
}
