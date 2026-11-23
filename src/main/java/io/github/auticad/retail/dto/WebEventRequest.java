package io.github.auticad.retail.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Evento del funnel del negozio online simulato. PURCHASE lo registra il backend, non il browser. */
public record WebEventRequest(
        @NotBlank @Size(min = 36, max = 36, message = "Identificativo di sessione non valido")
        String sessionId,

        @NotBlank
        @Pattern(regexp = "SESSION_START|PAGE_VIEW|PRODUCT_CLICK|ADD_TO_CART|CHECKOUT_START|PAYMENT_START",
                message = "Tipo di evento non valido")
        String type,

        Long productId) {
}
