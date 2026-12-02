package io.github.auticad.retail.dto;

import java.math.BigDecimal;

import io.github.auticad.retail.shop.PosContract;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Notifica server-to-server dell'esito di un pagamento. Non contiene mai il numero della carta.
 * La firma HMAC arriva nell'intestazione X-Signature.
 *
 * <p>Due mittenti sullo stesso indirizzo, distinti dalla presenza di {@code terminal}:
 * <ul>
 *   <li>simulatore di carta (online): senza {@code terminal}, esiti APPROVED o DECLINED, segreto PAYMENT_SECRET;</li>
 *   <li>terminale POS (fase 12): con {@code terminal}, anche CANCELLED ed EXPIRED, modalità di lettura, codice di
 *       autorizzazione, PIN verificato e istante dell'esito; segreto POS_SECRET e testo firmato di {@link PosContract}.</li>
 * </ul>
 */
public record PaymentNotification(
        @NotBlank String reference,
        @NotBlank @Pattern(regexp = "APPROVED|DECLINED|CANCELLED|EXPIRED") String outcome,
        @NotBlank String providerReference,
        @NotNull BigDecimal amount,
        String declineReason,
        @Size(max = 20) String terminal,
        @Size(max = 12) String readMode,
        @Size(max = 6) String authCode,
        Boolean pinVerified,
        Long completedAt) {

    /** Notifica del simulatore di carta: nessun campo del terminale. */
    public static PaymentNotification simulator(String reference, String outcome, String providerReference,
                                                BigDecimal amount, String declineReason) {
        return new PaymentNotification(reference, outcome, providerReference, amount, declineReason,
                null, null, null, null, null);
    }

    /** Vero se la notifica arriva da un terminale POS. */
    public boolean fromTerminal() {
        return terminal != null;
    }

    /** Testo firmato dal simulatore: campi separati da "|", importo con due decimali. */
    public String canonical() {
        return String.join("|", reference, outcome, providerReference, amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                declineReason == null ? "" : declineReason);
    }

    /** L'esito del terminale nel formato del contratto; da usare solo se {@link #fromTerminal()}. */
    public PosContract.Result posResult() {
        return new PosContract.Result(reference, terminal, outcome, providerReference, amount, readMode, authCode,
                pinVerified, declineReason, completedAt == null ? 0 : completedAt);
    }
}
