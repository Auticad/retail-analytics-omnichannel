package io.github.auticad.retail.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Dati del cliente dell'ordine online: sintetici, servono a simulare il checkout. */
public record CustomerRequest(
        @NotBlank(message = "Il nome è obbligatorio") @Size(max = 60)
        String firstName,

        @NotBlank(message = "Il cognome è obbligatorio") @Size(max = 60)
        String lastName,

        @NotBlank(message = "L'email è obbligatoria") @Email(message = "Email non valida") @Size(max = 120)
        String email,

        @NotBlank(message = "L'indirizzo è obbligatorio") @Size(max = 120)
        String addressLine,

        @NotBlank(message = "Il CAP è obbligatorio") @Size(max = 10)
        String postalCode,

        @NotBlank(message = "La città è obbligatoria") @Size(max = 60)
        String city,

        @NotBlank(message = "La provincia è obbligatoria") @Size(min = 2, max = 2, message = "Due lettere")
        String province,

        @NotNull(message = "Serve il consenso privacy") @AssertTrue(message = "Serve il consenso privacy")
        Boolean privacyConsent) {
}
