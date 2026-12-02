package io.github.auticad.retail.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Stato del carrello: PENDING (in attesa del pagamento con carta), PAID (scontrino emesso), DECLINED; col
 * terminale POS anche CANCELLED ed EXPIRED. paymentUrl è valorizzato solo per la carta col simulatore in attesa;
 * change (resto) solo per i contanti; terminalCode ed expiresAt solo per il pagamento sul terminale
 * (expiresAt: fino a quando vale la richiesta, ora del server).
 */
public record CheckoutResponse(String id, String status, String channel, String storeCode, Integer units,
                               BigDecimal totalAmount, BigDecimal discountTotal, String paymentMethod,
                               BigDecimal cashReceived, BigDecimal change, String paymentUrl,
                               Long transactionId, String transactionNumber, String declineReason,
                               List<CheckoutLineResponse> lines, String terminalCode, LocalDateTime expiresAt) {
}
