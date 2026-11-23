package io.github.auticad.retail.generator;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Riga di vendita: la grana della tabella sale. */
public record GenLine(long transactionId, LocalDate saleDate, long storeId, long productId, long variantId,
                      int quantity, BigDecimal listPrice, BigDecimal unitPrice, BigDecimal amount,
                      BigDecimal costAmount, BigDecimal discountAmount) {
}
