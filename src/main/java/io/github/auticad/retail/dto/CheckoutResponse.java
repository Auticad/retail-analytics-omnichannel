package io.github.auticad.retail.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Stato del carrello: PENDING (in attesa del pagamento con carta), PAID (scontrino emesso), DECLINED.
 * paymentUrl è valorizzato solo per la carta in attesa; change (resto) solo per i contanti.
 */
public record CheckoutResponse(String id, String status, String channel, String storeCode, Integer units,
                               BigDecimal totalAmount, BigDecimal discountTotal, String paymentMethod,
                               BigDecimal cashReceived, BigDecimal change, String paymentUrl,
                               Long transactionId, String transactionNumber, String declineReason,
                               List<CheckoutLineResponse> lines) {
}
