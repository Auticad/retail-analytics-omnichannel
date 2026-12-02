package io.github.auticad.retail.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Vendita dalla cassa simulata (channel STORE) o ordine del negozio online (channel ONLINE, sempre WEB01).
 * businessDateTime vuoto = adesso; si può indicare una data passata per simulare giorni precedenti.
 * paymentMethod: CASH contanti; CARD carta col simulatore di pagamento; POS carta sul terminale del negozio
 * (solo canale STORE, fase 12).
 */
public record CheckoutRequest(
        @NotNull(message = "Il canale è obbligatorio")
        @Pattern(regexp = "STORE|ONLINE", message = "Canale non valido: STORE oppure ONLINE")
        String channel,

        Long storeId,

        @Size(max = 10) String registerCode,

        @Size(max = 20) String operatorCode,

        LocalDateTime businessDateTime,

        @NotEmpty(message = "Il carrello è vuoto")
        @Valid
        List<CheckoutLineRequest> lines,

        @Size(max = 30) String promoCode,

        @Valid
        CustomerRequest customer,

        @Size(max = 20) String loyaltyCard,

        @NotNull(message = "Il metodo di pagamento è obbligatorio")
        @Pattern(regexp = "CASH|CARD|POS", message = "Metodo non valido: CASH, CARD oppure POS")
        String paymentMethod,

        @Positive(message = "L'importo ricevuto deve essere maggiore di zero")
        BigDecimal cashReceived,

        @Size(max = 36) String sessionId) {
}
