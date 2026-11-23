package io.github.auticad.retail.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Riga del carrello. variantId è facoltativo (senza, si usa la prima variante dell'articolo);
 * unitPrice è facoltativo (senza, prezzo di listino) e, se diverso dal listino, richiede priceReason.
 */
public record CheckoutLineRequest(
        @NotNull(message = "L'articolo è obbligatorio")
        Long productId,

        Long variantId,

        @NotNull(message = "La quantità è obbligatoria")
        @Positive(message = "La quantità deve essere maggiore di zero")
        Integer quantity,

        @Positive(message = "Il prezzo deve essere maggiore di zero")
        BigDecimal unitPrice,

        @Size(max = 80, message = "Al massimo 80 caratteri")
        String priceReason) {
}
