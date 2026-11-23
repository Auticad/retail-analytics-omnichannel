package io.github.auticad.retail.generator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Scontrino (negozio) od ordine (online). */
public record GenTransaction(long id, long storeId, String channel, String number, LocalDate businessDate,
                             LocalDateTime createdAt, String registerCode, String operatorCode,
                             String paymentMethod, int units, BigDecimal totalAmount) {
}
