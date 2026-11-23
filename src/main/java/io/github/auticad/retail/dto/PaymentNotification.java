package io.github.auticad.retail.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Notifica server-to-server del simulatore di pagamento. Non contiene mai il numero della carta.
 * La firma HMAC arriva nell'intestazione X-Signature.
 */
public record PaymentNotification(
        @NotBlank String reference,
        @NotBlank @Pattern(regexp = "APPROVED|DECLINED") String outcome,
        @NotBlank String providerReference,
        @NotNull BigDecimal amount,
        String declineReason) {

    /** Testo firmato: campi separati da "|", importo con due decimali. */
    public String canonical() {
        return String.join("|", reference, outcome, providerReference, amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                declineReason == null ? "" : declineReason);
    }
}
